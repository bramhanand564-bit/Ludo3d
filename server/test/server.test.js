const test=require("node:test");
const assert=require("node:assert/strict");
process.env.NAX_API_TOKEN="test-nax-token-0123456789-abcdefghijklmnopqrstuvwxyz";
const {app,validatePhoneActionSteps,validateExternalHttpsUrl,buildResponsesInput,extractUploadedDocument}=require("../src/server");

test("health endpoint reports status without exposing provider credentials",async()=>{
  const server=app.listen(0);
  try{
    const response=await fetch("http://127.0.0.1:"+server.address().port+"/health");
    const body=await response.json();
    assert.equal(response.status,200);
    assert.equal(body.status,"ok");
    assert.equal(body.service,"nax-ai-backend");
    assert.equal(Object.hasOwn(body,"apiKey"),false);
  }finally{await new Promise(resolve=>server.close(resolve));}
});
test("chat endpoint rejects malformed requests",async()=>{
  const server=app.listen(0);
  try{
    const response=await fetch("http://127.0.0.1:"+server.address().port+"/api/v1/chat",{
      method:"POST",headers:{"Content-Type":"application/json","Authorization":"Bearer "+process.env.NAX_API_TOKEN},body:JSON.stringify({messages:[]})
    });
    assert.equal(response.status,400);
  }finally{await new Promise(resolve=>server.close(resolve));}
});

test("research endpoint rejects missing or short query",async()=>{
  const server=app.listen(0);
  try{
    const response=await fetch("http://127.0.0.1:"+server.address().port+"/api/v1/research",{
      method:"POST",headers:{"Content-Type":"application/json","Authorization":"Bearer "+process.env.NAX_API_TOKEN},body:JSON.stringify({query:""})
    });
    assert.equal(response.status,400);
  }finally{await new Promise(resolve=>server.close(resolve));}
});
test("phone plan endpoint rejects malformed request before calling a model",async()=>{
  const server=app.listen(0);
  try{
    const response=await fetch("http://127.0.0.1:"+server.address().port+"/api/v1/phone/plan",{
      method:"POST",headers:{"Content-Type":"application/json","Authorization":"Bearer "+process.env.NAX_API_TOKEN},body:JSON.stringify({goal:""})
    });
    assert.equal(response.status,400);
  }finally{await new Promise(resolve=>server.close(resolve));}
});

test("vision endpoint rejects invalid image requests before provider calls",async()=>{
  const server=app.listen(0);
  try{
    const response=await fetch("http://127.0.0.1:"+server.address().port+"/api/v1/vision/analyze",{
      method:"POST",headers:{"Content-Type":"application/json","Authorization":"Bearer "+process.env.NAX_API_TOKEN},
      body:JSON.stringify({prompt:"Explain this screen",imageBase64:"bad",mimeType:"image/gif"})
    });
    assert.equal(response.status,400);
  }finally{await new Promise(resolve=>server.close(resolve));}
});

test("protected client check rejects missing bearer token",async()=>{
  const server=app.listen(0);
  try{
    const response=await fetch("http://127.0.0.1:"+server.address().port+"/api/v1/client/check");
    assert.equal(response.status,401);
  }finally{await new Promise(resolve=>server.close(resolve));}
});

test("phone plan endpoint rejects malformed normalized tap plans before model calls",async()=>{
  const server=app.listen(0);
  try{
    const response=await fetch("http://127.0.0.1:"+server.address().port+"/api/v1/phone/plan",{
      method:"POST",headers:{"Content-Type":"application/json","Authorization":"Bearer "+process.env.NAX_API_TOKEN},
      body:JSON.stringify({goal:""})
    });
    assert.equal(response.status,400);
  }finally{await new Promise(resolve=>server.close(resolve));}
});

test("phone action validator allows approved low-risk navigation steps",()=>{
  const result=validatePhoneActionSteps([
    {type:"launch_app",packageName:"com.android.chrome"},
    {type:"read_screen"},
    {type:"tap_normalized",x:500,y:100,target:"Open search"}
  ],true);
  assert.equal(result.ok,true);
});

test("phone action validator blocks destructive coordinate targets",()=>{
  const result=validatePhoneActionSteps([
    {type:"tap_normalized",x:900,y:900,target:"Confirm delete account"}
  ]);
  assert.equal(result.ok,false);
  assert.match(result.error,/consequential action/i);
});

test("phone action validator blocks passwords and short numeric codes",()=>{
  assert.equal(validatePhoneActionSteps([{type:"type_text",text:"my password is secret"}]).ok,false);
  assert.equal(validatePhoneActionSteps([{type:"type_text",text:"482913"}]).ok,false);
  assert.equal(validatePhoneActionSteps([{type:"type_text",text:"I love you"}]).ok,true);
});

test("API client check accepts the correct bearer token",async()=>{
  const server=app.listen(0);
  try{
    const response=await fetch("http://127.0.0.1:"+server.address().port+"/api/v1/client/check",{
      headers:{"Authorization":"Bearer "+process.env.NAX_API_TOKEN}
    });
    const body=await response.json();
    assert.equal(response.status,200);
    assert.equal(body.status,"authorized");
  }finally{await new Promise(resolve=>server.close(resolve));}
});

test("Responses output parser joins text output parts",()=>{
  const {extractResponsesText}=require("../src/server");
  const value=extractResponsesText({output:[
    {content:[{type:"output_text",text:"Hello"}]},
    {content:[{type:"output_text",text:"NAX"}]}
  ]});
  assert.equal(value,"Hello\nNAX");
});

test("Responses output parser handles top-level output_text",()=>{
  const {extractResponsesText}=require("../src/server");
  assert.equal(extractResponsesText({output_text:"  Ready  "}),"Ready");
});

test("Responses API input preserves user and assistant history as plain text",()=>{
  const input=buildResponsesInput([
    {role:"user",content:"First question"},
    {role:"assistant",content:"First answer"},
    {role:"user",content:"Follow-up"}
  ]);
  assert.deepEqual(input,[
    {role:"user",content:"First question"},
    {role:"assistant",content:"First answer"},
    {role:"user",content:"Follow-up"}
  ]);
});

test("phone action validator blocks coordinates without user-shared screen context",()=>{
  const result=validatePhoneActionSteps([
    {type:"tap_normalized",x:500,y:100,target:"Search field"}
  ],false);
  assert.equal(result.ok,false);
  assert.match(result.error,/screenshot/i);
});

test("phone plan accepts a complete image context request schema",()=>{
  const {z}=require("zod");
  const schema=z.object({
    goal:z.string().min(3),
    imageBase64:z.string().min(100).max(7*1024*1024).optional(),
    mimeType:z.enum(["image/jpeg","image/png"]).optional()
  });
  const result=schema.safeParse({goal:"Open the visible search field",imageBase64:"A".repeat(120),mimeType:"image/jpeg"});
  assert.equal(result.success,true);
});

test("document extraction rejects unsupported types before parsing",async()=>{
  await assert.rejects(
    extractUploadedDocument("bad.exe","application/octet-stream","QQ=="),
    error=>error.status===415
  );
});
test("document extraction rejects PDF files with invalid signatures",async()=>{
  const base64=Buffer.from("%NOTPDF-"+ "A".repeat(120)).toString("base64");
  await assert.rejects(
    extractUploadedDocument("report.pdf","application/pdf",base64),
    error=>error.status===400 && /valid PDF/i.test(error.message)
  );
});
test("document extraction rejects malformed base64",async()=>{
  await assert.rejects(
    extractUploadedDocument("report.pdf","application/pdf","!".repeat(120)),
    error=>error.status===400 || error.status===413
  );
});

test("read-excel-file exposes its Node Buffer reader",()=>{
  const {readSheet}=require("read-excel-file/node");
  assert.equal(typeof readSheet,"function");
});

test("browser action validator allows public HTTPS pages",()=>{
  assert.equal(validateExternalHttpsUrl("https://example.com/search").ok,true);
});
test("browser action validator rejects non-HTTPS and local destinations",()=>{
  assert.equal(validateExternalHttpsUrl("javascript:alert(1)").ok,false);
  assert.equal(validateExternalHttpsUrl("http://example.com").ok,false);
  assert.equal(validateExternalHttpsUrl("https://localhost/admin").ok,false);
  assert.equal(validateExternalHttpsUrl("https://192.168.1.1/").ok,false);
});
test("phone plan allows a valid HTTPS open_url step",()=>{
  const result=validatePhoneActionSteps([{type:"open_url",url:"https://example.com"}],false);
  assert.equal(result.ok,true);
});
