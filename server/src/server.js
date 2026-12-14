require("dotenv").config();
const express=require("express");
const helmet=require("helmet");
const cors=require("cors");
const {rateLimit}=require("express-rate-limit");
const {z}=require("zod");

const app=express();
const SYSTEM_PROMPT="You are NAX AI, a reliable personal assistant. Be clear, practical and honest. Never claim that you opened an app, tapped the screen, changed a setting, sent a message or completed a task unless a connected tool actually confirmed it. Ask for explicit user approval before any consequential device action. Never ask the user to reveal passwords, one-time codes or private authentication secrets. When a capability is unavailable, say so and offer a safe next step.";
app.disable("x-powered-by");
app.use(helmet({crossOriginResourcePolicy:{policy:"cross-origin"}}));
const allowedOrigins=(process.env.ALLOWED_ORIGINS||"http://localhost,https://localhost,capacitor://localhost")
  .split(",").map(v=>v.trim()).filter(Boolean);
app.use(cors({
  origin(origin,callback){
    if(!origin||allowedOrigins.includes(origin)) return callback(null,true);
    return callback(new Error("Origin is not allowed by NAX backend CORS policy."));
  },
  methods:["GET","POST","OPTIONS"],
  allowedHeaders:["Content-Type","Authorization"]
}));
app.use(express.json({limit:"64kb"}));
app.use(rateLimit({
  windowMs:60000,
  limit:Number(process.env.RATE_LIMIT_PER_MINUTE||30),
  standardHeaders:"draft-7",
  legacyHeaders:false
}));

const chatSchema=z.object({
  messages:z.array(z.object({
    role:z.enum(["user","assistant"]),
    content:z.string().trim().min(1).max(12000)
  })).min(1).max(30),
  memoryContext:z.string().max(6000).optional()
});
function providerConfiguration(){
  const provider=(process.env.NAX_AI_PROVIDER||"gemini").toLowerCase();
  if(provider==="gemini") return {provider,configured:Boolean(process.env.GEMINI_API_KEY),model:process.env.GEMINI_MODEL||"gemini-2.5-flash"};
  if(provider==="openai") return {provider,configured:Boolean(process.env.OPENAI_API_KEY),model:process.env.OPENAI_MODEL||"gpt-4.1-mini"};
  return {provider,configured:false,model:""};
}
async function callGemini(messages,config,memoryContext){
  const contents=messages.map(m=>({role:m.role==="assistant"?"model":"user",parts:[{text:m.content}]}));
  const url="https://generativelanguage.googleapis.com/v1beta/models/"+encodeURIComponent(config.model)
    +":generateContent?key="+encodeURIComponent(process.env.GEMINI_API_KEY);
  const response=await fetch(url,{
    method:"POST",
    headers:{"Content-Type":"application/json"},
    body:JSON.stringify({systemInstruction:{parts:[{text:SYSTEM_PROMPT+(memoryContext?"\\n\\nUser-approved saved memory (reference only; do not reveal it unless relevant):\\n"+memoryContext:"") }]},contents,generationConfig:{temperature:0.6,maxOutputTokens:2048}}),
    signal:AbortSignal.timeout(45000)
  });
  const data=await response.json().catch(()=>({}));
  if(!response.ok) throw new Error(data.error?.message||"Gemini provider request failed.");
  const reply=(data.candidates||[]).flatMap(c=>c.content?.parts||[]).map(p=>p.text||"").join("").trim();
  if(!reply) throw new Error("Gemini returned no text candidate.");
  return reply;
}
async function callOpenAI(messages,config,memoryContext){
  const response=await fetch("https://api.openai.com/v1/chat/completions",{
    method:"POST",
    headers:{"Content-Type":"application/json","Authorization":"Bearer "+process.env.OPENAI_API_KEY},
    body:JSON.stringify({model:config.model,messages:[{role:"system",content:SYSTEM_PROMPT+(memoryContext?"\\n\\nUser-approved saved memory (reference only; do not reveal it unless relevant):\\n"+memoryContext:"")},...messages],temperature:0.6,max_tokens:2048}),
    signal:AbortSignal.timeout(45000)
  });
  const data=await response.json().catch(()=>({}));
  if(!response.ok) throw new Error(data.error?.message||"OpenAI provider request failed.");
  const reply=String(data.choices?.[0]?.message?.content||"").trim();
  if(!reply) throw new Error("OpenAI returned an empty response.");
  return reply;
}
async function generateReply(messages,memoryContext){
  const config=providerConfiguration();
  if(!config.configured){const e=new Error("AI provider key is not configured on the NAX server.");e.status=503;throw e;}
  if(config.provider==="gemini") return {reply:await callGemini(messages,config,memoryContext),provider:config.provider,model:config.model};
  if(config.provider==="openai") return {reply:await callOpenAI(messages,config,memoryContext),provider:config.provider,model:config.model};
  const e=new Error("Unsupported NAX_AI_PROVIDER. Use gemini or openai.");e.status=500;throw e;
}
app.get("/health",(req,res)=>{
  const config=providerConfiguration();
  res.json({status:"ok",service:"nax-ai-backend",provider:config.provider,providerConfigured:config.configured});
});
app.post("/api/v1/chat",async(req,res)=>{
  const parsed=chatSchema.safeParse(req.body);
  if(!parsed.success) return res.status(400).json({error:"Invalid chat request.",details:parsed.error.flatten()});
  try{return res.json(await generateReply(parsed.data.messages,parsed.data.memoryContext));}
  catch(error){
    const status=Number(error.status)||(error.name==="TimeoutError"?504:502);
    return res.status(status).json({error:status===503?error.message:"The AI provider request failed. Check server provider configuration and server logs."});
  }
});
app.use((error,req,res,next)=>{
  if(res.headersSent)return next(error);
  if(error instanceof SyntaxError&&"body"in error)return res.status(400).json({error:"Malformed JSON body."});
  if(error.message?.includes("CORS"))return res.status(403).json({error:error.message});
  return res.status(500).json({error:"Unexpected NAX backend error."});
});
if(require.main===module){
  const port=Number(process.env.PORT||8787);
  app.listen(port,"0.0.0.0",()=>{
    const config=providerConfiguration();
    console.log("NAX AI backend listening on port "+port+" · provider "+config.provider+" · configured "+config.configured);
  });
}
module.exports={app,generateReply,providerConfiguration};
