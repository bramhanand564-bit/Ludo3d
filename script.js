(function () {
"use strict";
const names={classic:"Morph Classic",nano:"Morph Nano",aurora:"Morph Aurora",mecha:"Morph Mecha",pet:"Morph Pet",element:"Morph Element",galaxy:"Morph Galaxy",leaf:"Morph Leaf",shadow:"Morph Shadow",holo:"Morph Holo"};
const captions={classic:"FRIENDLY DEFAULT",nano:"COMPACT MODE",aurora:"CREATIVE MODE",mecha:"POWER MODE",pet:"COMPANION MODE",element:"DYNAMIC MODE",galaxy:"FOCUS MODE",leaf:"CALM MODE",shadow:"STEALTH MODE",holo:"SCAN MODE"};
const taskForms={Research:"galaxy","Create content":"aurora","Plan my day":"leaf","Manage files":"nano"};
const root=document.documentElement,bot=document.getElementById("morph-bot"),modal=document.getElementById("morph-modal"),backendModal=document.getElementById("backend-modal"),toastNode=document.getElementById("toast"),chatMessages=document.getElementById("chat-messages"),tasks=[],history=[];let pendingFile=null;
let toastTimer=null;
function get(key,fallback){try{return localStorage.getItem(key)||fallback}catch(e){return fallback}}
function put(key,value){try{localStorage.setItem(key,value)}catch(e){}}
function toast(message){toastNode.textContent=message;toastNode.classList.add("show");clearTimeout(toastTimer);toastTimer=setTimeout(function(){toastNode.classList.remove("show")},2300)}
function mood(value,label){bot.dataset.mood=value;if(label)document.getElementById("bot-state-label").textContent="MORPHCLASSIC · "+label.toUpperCase()}
function setForm(form,announce){if(!names[form])form="classic";bot.dataset.form=form;put("nax-form",form);document.getElementById("form-caption").textContent=captions[form];document.getElementById("settings-form-name").textContent=names[form];document.getElementById("selected-form-label").textContent="Selected: "+names[form];document.querySelectorAll(".shape-choice").forEach(function(b){b.classList.toggle("selected",b.dataset.form===form)});if(announce)toast(names[form]+" activated")}
function setTheme(theme,announce){if(["neo","purple","cyan","sunset","light"].indexOf(theme)<0)theme="neo";root.dataset.theme=theme;put("nax-theme",theme);document.querySelectorAll(".theme-option").forEach(function(b){b.classList.toggle("selected",b.dataset.theme===theme)});if(announce)toast("Theme changed")}
function navigate(name){const target=document.getElementById("screen-"+name);if(!target)return;document.querySelectorAll(".screen").forEach(function(s){s.classList.remove("active")});target.classList.add("active");document.querySelectorAll(".nav-item").forEach(function(b){b.classList.toggle("active",b.dataset.screen===name)});if(name==="more"){refreshMemories();refreshReminders();refreshDocuments();refreshLocalModelStatus();}window.scrollTo({top:0,behavior:"smooth"})}
function openMorph(){modal.classList.remove("hidden")}
function closeMorph(){modal.classList.add("hidden")}
function appendLinkifiedText(container,value){
  const message=String(value==null?"":value);
  const pattern=/https:\/\/[^\\s<>"']+/gi;
  let cursor=0,match;
  while((match=pattern.exec(message))!==null){
    const raw=match[0];
    const clean=raw.replace(/[),.!?;:\\]]+$/,"");
    if(!clean)continue;
    container.appendChild(document.createTextNode(message.slice(cursor,match.index)));
    const link=document.createElement("a");
    link.className="chat-link";
    link.href=clean;
    link.target="_blank";
    link.rel="noopener noreferrer";
    link.dataset.naxBrowserUrl=clean;
    link.textContent=clean;
    container.appendChild(link);
    container.appendChild(document.createTextNode(raw.slice(clean.length)));
    cursor=match.index+raw.length;
  }
  container.appendChild(document.createTextNode(message.slice(cursor)));
}
async function openBrowserLink(rawUrl){
  let parsed;
  try{parsed=new URL(rawUrl)}catch(error){toast("This link is invalid");return}
  const host=parsed.hostname.toLowerCase();
  if(parsed.protocol!=="https:"||parsed.username||parsed.password||host==="localhost"||host.endsWith(".localhost")||host.endsWith(".local")||/^\\d+\\.\\d+\\.\\d+\\.\\d+$/.test(host)){
    toast("NAX opens public HTTPS links only");return
  }
  const bridge=nativeBridge();
  try{
    if(bridge&&bridge.openUrl){await bridge.openUrl({url:parsed.toString()});return}
    window.open(parsed.toString(),"_blank","noopener,noreferrer");
  }catch(error){toast(error.message||"Could not open this link")}
}
function addBubble(text,type){
  const row=document.createElement("div");
  row.className="chat-row "+(type==="user"?"user-row":"bot-row");
  const avatar=document.createElement("span");avatar.className="chat-avatar";avatar.textContent=type==="user"?"You":"N";
  const bubble=document.createElement("div");bubble.className="bubble "+(type==="user"?"user-bubble":"bot-bubble");
  appendLinkifiedText(bubble,text);
  const time=document.createElement("span");time.className="bubble-time";time.textContent="Just now";
  bubble.appendChild(time);row.appendChild(avatar);row.appendChild(bubble);chatMessages.appendChild(row);
  chatMessages.scrollTop=chatMessages.scrollHeight;
}
async function savePendingFileToVault(){
  if(!pendingFile){toast("Select a supported text file first");return}
  const bridge=nativeBridge();
  if(!bridge||!bridge.saveTextDocument){toast("Encrypted document vault requires the Android app");return}
  try{
    await bridge.saveTextDocument({name:pendingFile.name,mimeType:pendingFile.mimeType||"text/plain",content:pendingFile.content});
    toast("Saved "+pendingFile.name+" to the encrypted vault");
    await refreshDocuments();
  }catch(error){toast(error.message||"Could not save document")}
}
async function refreshDocuments(){
  const list=document.getElementById("document-list");if(!list)return;
  const bridge=nativeBridge();
  if(!bridge||!bridge.listTextDocuments){list.textContent="Encrypted document vault is available in the native Android app.";return}
  try{
    const result=await bridge.listTextDocuments({limit:100});list.replaceChildren();
    const items=result.items||[];
    if(!items.length){const empty=document.createElement("p");empty.className="muted";empty.textContent="No encrypted text documents saved yet.";list.appendChild(empty);return}
    items.forEach(function(item){
      const card=document.createElement("article");card.className="task-list-card";
      const title=document.createElement("strong");title.textContent=item.name;
      const meta=document.createElement("small");meta.textContent=item.mimeType+" · "+new Date(item.createdAt).toLocaleString();
      const actions=document.createElement("div");actions.className="document-actions";
      const attach=document.createElement("button");attach.type="button";attach.className="text-button";attach.dataset.action="document-attach";attach.dataset.documentId=item.id;attach.textContent="Attach to chat";
      const del=document.createElement("button");del.type="button";del.className="text-button";del.dataset.action="document-delete";del.dataset.documentId=item.id;del.textContent="Delete";
      actions.append(attach,del);card.append(title,meta,actions);list.appendChild(card);
    });
  }catch(error){list.textContent="Could not load documents: "+(error.message||"unknown error")}
}
async function attachStoredDocument(id){
  const bridge=nativeBridge();if(!bridge||!bridge.readTextDocument)return;
  try{
    const result=await bridge.readTextDocument({id});
    const items=await bridge.listTextDocuments({limit:100});
    const item=(items.items||[]).find(function(doc){return doc.id===id});
    pendingFile={name:item?item.name:"Saved document.txt",content:result.content,mimeType:item?item.mimeType:"text/plain"};
    navigate("chat");
    const status=document.getElementById("file-status");if(status)status.textContent="Attached from encrypted vault: "+pendingFile.name+". Press Send to share with your configured AI provider.";
    toast("Document attached to chat. Not sent yet.");
  }catch(error){toast(error.message||"Could not open document")}
}
async function deleteStoredDocument(id){
  const bridge=nativeBridge();if(!bridge||!id)return;
  if(!window.confirm("Delete this document from the encrypted vault?"))return;
  try{await bridge.deleteTextDocument({id});await refreshDocuments();toast("Document deleted")}catch(error){toast(error.message||"Could not delete document")}
}
async function clearDocumentVault(){
  const bridge=nativeBridge();if(!bridge||!bridge.clearTextDocuments){toast("Clear document vault requires Android app");return}
  if(!window.confirm("Permanently delete every document from the encrypted vault?"))return;
  try{const result=await bridge.clearTextDocuments();await refreshDocuments();toast("Deleted "+result.deletedCount+" documents")}catch(error){toast(error.message||"Could not clear document vault")}
}
function openFilePicker(){const picker=document.getElementById("nax-file-input");if(picker)picker.click()}
async function readSelectedFile(file){
  const status=document.getElementById("file-status");
  if(!file)return;
  const fileName=file.name||"";
  const isText=/\.(txt|md|csv|json|log|xml)$/i.test(fileName);
  const isStructured=/\.(pdf|docx|xlsx)$/i.test(fileName);
  if(!isText&&!isStructured){
    if(status)status.textContent="Unsupported file type. Choose TXT, Markdown, CSV, JSON, LOG, XML, PDF, DOCX or XLSX.";
    return;
  }
  if(isText){
    if(file.size>128*1024){if(status)status.textContent="Text file is too large. Maximum size is 128 KB.";return}
    try{
      const content=await file.text();
      if(content.length>8500){if(status)status.textContent="Text exceeds the 8,500-character limit. Select a smaller excerpt.";return}
      pendingFile={name:fileName,content:content,mimeType:file.type||"text/plain"};
      if(status)status.textContent="Attached: "+fileName+" · "+file.size+" bytes. Press Send to share it with your configured AI provider, or select another file.";
      toast("File attached. It has not been sent yet.");
    }catch(error){if(status)status.textContent="Could not read this file: "+(error.message||"unknown error")}
    return;
  }
  if(file.size>5*1024*1024){
    if(status)status.textContent="PDF/DOCX/XLSX files are limited to 5 MB.";
    return;
  }
  const base=backendUrl();
  if(!base){if(status)status.textContent="Connect the secure NAX backend before extracting PDF/DOCX/XLSX files.";return}
  const approved=window.confirm(
    "This document will be uploaded to your configured NAX backend for text extraction. It will not be sent to the AI provider until you press Send. Continue?"
  );
  if(!approved)return;
  if(status)status.textContent="Uploading your approved document to NAX backend for text extraction…";
  try{
    const buffer=await file.arrayBuffer();
    const bytes=new Uint8Array(buffer);
    let binary="";
    for(let offset=0;offset<bytes.length;offset+=32768){
      binary+=String.fromCharCode.apply(null,bytes.subarray(offset,Math.min(offset+32768,bytes.length)));
    }
    const fileBase64=btoa(binary);
    const response=await fetch(base+"/api/v1/documents/extract",{
      method:"POST",
      headers:await backendAuthHeaders({"Content-Type":"application/json","Accept":"application/json"}),
      body:JSON.stringify({name:fileName,mimeType:file.type||"application/octet-stream",fileBase64:fileBase64})
    });
    const data=await response.json().catch(function(){return {}});
    if(!response.ok)throw new Error(data.error||("Document extraction failed ("+response.status+")."));
    pendingFile={name:data.name||fileName,content:String(data.text||""),mimeType:data.mimeType||file.type||"text/plain"};
    if(status)status.textContent="Extracted "+fileName+(data.truncated?" · content truncated to 8,500 characters":"")+". Press Send to share extracted text with your AI provider.";
    toast("Document extracted. It has not been sent to AI yet.");
  }catch(error){
    if(status)status.textContent="Could not extract document: "+(error.message||"unknown error");
    toast(error.message||"Document extraction failed");
  }
}
function backendUrl(){return get("nax-backend-url","").trim().replace(/\/+$/,"")}
function validateBackendUrl(value){
  let parsed;
  try{parsed=new URL(value)}catch(error){throw new Error("Enter a valid backend URL.")}
  const localHosts=["localhost","127.0.0.1","::1","[::1]"];
  if(parsed.protocol!=="https:" && !(parsed.protocol==="http:"&&localHosts.includes(parsed.hostname)))
    throw new Error("Use HTTPS for any non-local server. Plain HTTP is allowed only for localhost testing.");
  if(parsed.username||parsed.password)throw new Error("Do not put credentials in the backend URL.");
  return parsed.toString().replace(/\/+$/,"");
}
async function getBackendToken(){
  const bridge=nativeBridge();
  if(bridge&&bridge.getSecureSecret){
    try{const result=await bridge.getSecureSecret({name:"backend-token"});if(result&&result.value)return result.value}catch(error){}
  }
  return get("nax-backend-token","");
}
async function saveBackendToken(token){
  const bridge=nativeBridge();
  if(bridge&&bridge.setSecureSecret){
    await bridge.setSecureSecret({name:"backend-token",value:token});
    put("nax-backend-token","");
  }else{
    put("nax-backend-token",token);
  }
}
async function backendAuthHeaders(extra){
  const token=await getBackendToken();
  if(!token||token.length<32)throw new Error("Add your NAX server access token in More → AI model connection.");
  const headers=Object.assign({},extra||{});
  headers.Authorization="Bearer "+token;
  return headers;
}
async function openBackendConfig(){
  document.getElementById("backend-url-input").value=backendUrl();
  document.getElementById("backend-token-input").value=await getBackendToken();
  document.getElementById("backend-status-label").textContent=backendUrl()?"Saved settings · not yet verified":"Not connected";
  backendModal.classList.remove("hidden");
}
function closeBackendConfig(){backendModal.classList.add("hidden")}
async function disconnectBackend(){
  if(!window.confirm("Disconnect this NAX backend and remove its saved access token from this device?"))return;
  const bridge=nativeBridge();
  try{
    if(bridge&&bridge.deleteSecureSecret)await bridge.deleteSecureSecret({name:"backend-token"});
    put("nax-backend-token","");
    put("nax-backend-url","");
    document.getElementById("backend-token-input").value="";
    document.getElementById("backend-url-input").value="";
    document.getElementById("backend-status-label").textContent="Disconnected";
    toast("NAX backend disconnected and local token removed");
    closeBackendConfig();
  }catch(error){toast(error.message||"Could not remove the saved backend token")}
}
async function testBackend(url,token){
  const raw=(url||backendUrl()).trim();
  if(!raw)throw new Error("Enter your backend URL first.");
  const base=validateBackendUrl(raw);
  const health=await fetch(base+"/health",{headers:{Accept:"application/json"}});
  if(!health.ok)throw new Error("Backend health check failed ("+health.status+").");
  const check=await fetch(base+"/api/v1/client/check",{
    headers:{"Accept":"application/json","Authorization":"Bearer "+token}
  });
  const data=await check.json().catch(function(){return {}});
  if(!check.ok)throw new Error(data.error||("Backend access check failed ("+check.status+")."));
  if(data.status!=="authorized")throw new Error("The backend did not authorize this device.");
  return data;
}
async function saveBackendConfig(){
  const url=document.getElementById("backend-url-input").value.trim().replace(/\/+$/,"");
  const token=document.getElementById("backend-token-input").value.trim();
  try{validateBackendUrl(url)}catch(error){toast(error.message);return}
  if(token.length<32){toast("Server access token must contain at least 32 characters");return}
  put("nax-backend-url",url);
  document.getElementById("backend-status-label").textContent="Encrypting token and testing connection…";
  try{
    await saveBackendToken(token);
    const data=await testBackend(url,token);
    document.getElementById("backend-status-label").textContent=data.providerConfigured?"Connected · private token verified · AI ready":"Connected · private token verified · provider key missing";
    toast(data.providerConfigured?"NAX backend connected securely":"Backend authorized; add provider key on the server");
  }catch(error){
    document.getElementById("backend-status-label").textContent="Settings saved · connection failed";
    toast(error.message||"Backend connection failed");
  }
}
function persistChatMessage(role,content){const bridge=nativeBridge();if(!bridge||!bridge.saveConversationMessage)return;bridge.saveConversationMessage({role:role,content:content}).catch(function(error){toast("Encrypted chat history could not be saved: "+(error.message||"unknown error"))})}
async function restoreEncryptedChat(){const bridge=nativeBridge();if(!bridge||!bridge.listConversationHistory)return;try{const result=await bridge.listConversationHistory({limit:100});const items=result.items||[];if(!items.length)return;chatMessages.replaceChildren();history.length=0;items.forEach(function(item){history.push({role:item.role,content:item.content});addBubble(item.content,item.role==="assistant"?"bot":"user")});mood("happy","history restored")}catch(error){toast("Could not restore encrypted chat history")}}
async function clearEncryptedChat(){if(!window.confirm("Clear all saved NAX chat history from this device?"))return;const bridge=nativeBridge();try{if(bridge&&bridge.clearConversationHistory)await bridge.clearConversationHistory();history.length=0;chatMessages.replaceChildren();addBubble("Chat history cleared. What would you like to work on?","bot");toast("Encrypted chat history cleared")}catch(error){toast(error.message||"Could not clear chat history")}}
async function sendChat(text,trackedTaskId){
  let message=String(text||"").trim();
  const attached=pendingFile;
  if(!message&&!attached)return;
  if(!message&&attached)message="Please summarize and explain the attached document.";
  let modelMessage=message;
  if(attached)modelMessage+="\n\nAttached file: "+attached.name+"\n"+attached.content;
  addBubble(message+(attached?"\n📎 "+attached.name:""),"user");
  pendingFile=null;
  const fileStatus=document.getElementById("file-status");
  if(fileStatus)fileStatus.textContent="No file attached.";
  document.getElementById("chat-input").value="";
  history.push({role:"user",content:modelMessage});
  persistChatMessage("user",modelMessage);
  if(history.length>20)history.splice(0,history.length-20);
  mood("thinking","thinking");

  if(get("nax-ai-mode","cloud")==="local"){
    const local=localLlmBridge();
    if(!local){
      const error="Local LLM requires the NAX Android APK. Open the app on Android and load the model in More → Local LLM.";
      addBubble(error,"bot");
      if(trackedTaskId)updateTrackedTask(trackedTaskId,"failed",error,0);
      mood("idle","local model unavailable");
      return;
    }
    try{
      const state=await local.getLocalModelStatus();
      if(!state.ready){
        const error=state.downloaded
          ?"The Qwen3 model is downloaded but not loaded. Open More → Local LLM and tap Load."
          :"The Qwen3 model is not downloaded. Open More → Local LLM and tap Download / Load (about 614 MB).";
        throw new Error(error);
      }
      const transcript=history.slice(-8).map(function(item){
        return (item.role==="assistant"?"NAX":"User")+": "+String(item.content||"");
      }).join("\n\n").slice(-10500);
      const result=await local.generateLocalReply({prompt:transcript});
      const reply=String(result.reply||"").trim();
      if(!reply)throw new Error("The local model returned an empty response.");
      history.push({role:"assistant",content:reply});
      persistChatMessage("assistant",reply);
      addBubble(reply,"bot");
      if(trackedTaskId)updateTrackedTask(trackedTaskId,"review","Local on-device AI response is ready in Chat.",80);
      mood("happy","local reply ready");
      return;
    }catch(error){
      addBubble("Local AI could not answer: "+(error.message||"unknown error"),"bot");
      if(trackedTaskId)updateTrackedTask(trackedTaskId,"failed","Local AI failed: "+(error.message||"unknown error"),0);
      mood("idle","local inference error");
      return;
    }
  }

  const base=backendUrl();
  if(!base){
    const error="AI is not connected. Either load and select the on-device Local LLM in More, or connect your secure NAX backend. Do not paste an API key here.";
    addBubble(error,"bot");
    if(trackedTaskId)updateTrackedTask(trackedTaskId,"failed","Backend is not connected and Local mode is not selected.",0);
    mood("idle","not connected");
    return;
  }
  try{
    const response=await fetch(base+"/api/v1/chat",{
      method:"POST",
      headers:await backendAuthHeaders({"Content-Type":"application/json","Accept":"application/json"}),
      body:JSON.stringify({messages:history.slice(-16),memoryContext:await getOptInMemoryContext(message)})
    });
    const data=await response.json().catch(function(){return {}});
    if(!response.ok)throw new Error(data.error||("AI request failed ("+response.status+")."));
    const reply=String(data.reply||"").trim();
    if(!reply)throw new Error("The AI server returned an empty response.");
    history.push({role:"assistant",content:reply});
    persistChatMessage("assistant",reply);
    addBubble(reply,"bot");
    if(trackedTaskId)updateTrackedTask(trackedTaskId,"review","AI response is ready in Chat. Review the answer and decide the next step.",80);
    mood("happy","ready");
  }catch(error){
    addBubble("I could not reach the AI service: "+error.message+" Check the backend URL and server provider configuration.","bot");
    if(trackedTaskId)updateTrackedTask(trackedTaskId,"failed","AI request failed: "+error.message,0);
    mood("idle","connection error");
  }
}
async function startVoiceInput(){const bridge=window.Capacitor&&window.Capacitor.Plugins&&window.Capacitor.Plugins.NaxBridge;try{if(bridge&&bridge.listen){const result=await bridge.listen({language:"en-IN"});document.getElementById("chat-input").value=result.transcript||"";document.getElementById("chat-input").focus();if(result.transcript)toast("Voice captured · review before sending");return}const Recognition=window.SpeechRecognition||window.webkitSpeechRecognition;if(!Recognition){toast("Voice input is not supported in this browser. Use the native Android app.");return}const recognition=new Recognition();recognition.lang="en-IN";recognition.interimResults=false;recognition.maxAlternatives=1;recognition.onresult=function(event){const transcript=event.results&&event.results[0]&&event.results[0][0]?event.results[0][0].transcript:"";document.getElementById("chat-input").value=transcript;document.getElementById("chat-input").focus();toast("Voice captured · review before sending")};recognition.onerror=function(event){toast("Voice input error: "+event.error)};recognition.start()}catch(error){toast(error.message||"Voice input failed")}}
function nativeBridge(){return window.Capacitor&&window.Capacitor.Plugins&&window.Capacitor.Plugins.NaxBridge?window.Capacitor.Plugins.NaxBridge:null}
function localLlmBridge(){return window.Capacitor&&window.Capacitor.Plugins&&window.Capacitor.Plugins.NaxLocalLlm?window.Capacitor.Plugins.NaxLocalLlm:null}
async function refreshLocalModelStatus(){
  const status=document.getElementById("local-model-status");
  const plugin=localLlmBridge();
  if(!status)return;
  if(!plugin){status.textContent="Local inference is available in the installed Android APK, not in a regular browser tab.";return}
  try{
    const model=await plugin.getLocalModelStatus();
    if(model.ready)status.textContent="Ready in memory · "+model.modelName+" · CPU";
    else if(model.downloaded)status.textContent="Downloaded · "+model.modelName+" · tap Download / Load to initialize it";
    else status.textContent="Not downloaded · first download approximately 614 MB";
    const button=document.querySelector('[data-action="local-model-prepare"]');
    if(button)button.textContent=model.ready?"Model ready":"Download / Load Qwen3 model";
  }catch(error){status.textContent="Could not check local model: "+(error.message||"unknown error")}
}
async function prepareLocalModel(){
  const plugin=localLlmBridge(),status=document.getElementById("local-model-status");
  if(!plugin){toast("Install the NAX Android APK to use local inference");return}
  let listener=null;
  try{
    if(status)status.textContent="Preparing the local model…";
    if(plugin.addListener){
      listener=await plugin.addListener("localModelProgress",function(event){
        if(status)status.textContent="Downloading Qwen3 model… "+Math.max(0,Math.min(100,Number(event.progress)||0))+"%";
      });
    }
    const result=await plugin.prepareLocalModel();
    if(status)status.textContent="Ready in memory · "+(result.modelName||"Qwen3-0.6B")+" · CPU · prompts stay on this phone in Local mode";
    toast("On-device Qwen3 model is ready");
  }catch(error){
    if(status)status.textContent="Local model setup failed: "+(error.message||"unknown error");
    toast(error.message||"Could not prepare local model");
  }finally{
    if(listener&&listener.remove)listener.remove();
    refreshLocalModelStatus();
  }
}
async function unloadLocalModel(){
  const plugin=localLlmBridge();
  if(!plugin){toast("Local model requires the Android APK");return}
  try{await plugin.unloadLocalModel();await refreshLocalModelStatus();toast("Local model unloaded from memory")}
  catch(error){toast(error.message||"Could not unload local model")}
}
async function deleteLocalModel(){
  const plugin=localLlmBridge();
  if(!plugin){toast("Local model requires the Android APK");return}
  if(!window.confirm("Delete the downloaded Qwen3 model (about 614 MB) from this phone?"))return;
  try{await plugin.deleteLocalModel();await refreshLocalModelStatus();toast("Downloaded local model deleted")}
  catch(error){toast(error.message||"Could not delete local model")}
}

let reminderItems=[];
function renderReminders(){
  const list=document.getElementById("reminder-list");if(!list)return;
  list.replaceChildren();
  if(!reminderItems.length){
    const empty=document.createElement("p");empty.className="muted";
    empty.textContent="No scheduled reminders saved on this device.";
    list.appendChild(empty);return;
  }
  reminderItems.forEach(function(item){
    const card=document.createElement("article");card.className="task-list-card";
    const title=document.createElement("strong");title.textContent=item.title||"NAX reminder";
    const detail=document.createElement("p");
    const repeat=Number(item.repeatMinutes)||0;
    const repeatLabel=repeat>0?(repeat===15?"15 min":repeat===60?"hourly":repeat===1440?"daily":repeat===10080?"weekly":repeat+" min"):"Once";
    detail.textContent=(item.body||"")+" · Due "+new Date(item.dueAt||Date.now()).toLocaleString()+" · "+repeatLabel;
    const cancel=document.createElement("button");cancel.type="button";cancel.className="text-button";
    cancel.dataset.action="reminder-cancel";cancel.dataset.reminderId=item.id;
    cancel.textContent="Cancel reminder";
    card.append(title,detail,cancel);list.appendChild(card);
  });
}
async function refreshReminders(){
  const bridge=nativeBridge();
  if(!bridge||!bridge.listReminders){reminderItems=[];renderReminders();return}
  try{
    const result=await bridge.listReminders({limit:200});
    reminderItems=(result.items||[]).map(function(row){
      try{return Object.assign({id:row.id},JSON.parse(row.payload))}catch(error){return null}
    }).filter(Boolean);
  }catch(error){
    toast("Could not load encrypted reminders");
    reminderItems=[];
  }
  renderReminders();
}
async function cancelNativeReminder(id){
  if(!id)return;
  if(!window.confirm("Cancel this reminder?"))return;
  const bridge=nativeBridge();if(!bridge)return;
  try{
    await bridge.cancelReminder({id:id});
    await refreshReminders();
    toast("Reminder cancelled");
  }catch(error){toast(error.message||"Could not cancel reminder")}
}
async function scheduleNativeReminder(){
  const bridge=nativeBridge();
  if(!bridge||!bridge.scheduleReminder){toast("Reminder scheduling requires the native Android app");return}
  const title=document.getElementById("reminder-title").value.trim();
  const body=document.getElementById("reminder-body").value.trim();
  const delay=Number(document.getElementById("reminder-delay-minutes").value);
  if(!title||!body){toast("Enter a reminder title and note");return}
  if(!Number.isInteger(delay)||delay<1||delay>43200){toast("Choose a delay from 1 minute to 30 days");return}
  const status=document.getElementById("reminder-status");
  status.textContent="Requesting Android notification permission and scheduling…";
  try{
    const repeat=Number(document.getElementById("reminder-repeat").value||0);
    const reminderId="nax-reminder-"+Date.now()+"-"+Math.random().toString(36).slice(2,10);const result=await bridge.scheduleReminder({id:reminderId,title:title,body:body,delayMinutes:delay,repeatMinutes:repeat});
    
    document.getElementById("reminder-title").value="";document.getElementById("reminder-body").value="";
    status.textContent="Scheduled on this device · "+delay+" minute(s).";
    await refreshReminders();toast("NAX reminder scheduled");
  }catch(error){status.textContent="Could not schedule: "+(error.message||"unknown error");toast(error.message||"Reminder scheduling failed")}
}
async function refreshMemories(){const list=document.getElementById("memory-list");if(!list)return;const bridge=nativeBridge();if(!bridge){list.textContent="Encrypted memory vault is available in the Android APK.";return}try{const result=await bridge.listMemories({limit:50});list.replaceChildren();if(!result.items||!result.items.length){const empty=document.createElement("p");empty.className="muted";empty.textContent="No saved memories yet.";list.appendChild(empty);return}result.items.forEach(function(item){const card=document.createElement("article");card.className="task-list-card";const body=document.createElement("p");body.textContent=item.content;const meta=document.createElement("small");meta.textContent=new Date(item.createdAt).toLocaleString();const del=document.createElement("button");del.type="button";del.className="text-button";del.dataset.action="memory-delete";del.dataset.memoryId=item.id;del.textContent="Delete";card.append(body,meta,del);list.appendChild(card)})}catch(error){list.textContent="Could not read memory vault: "+(error.message||"unknown error")}}
async function clearAllMemories(){const bridge=nativeBridge();if(!bridge||!bridge.clearMemories){toast("Clear all requires the native Android app");return}if(!window.confirm("Permanently delete every saved NAX memory from this device? This cannot be undone."))return;try{const result=await bridge.clearMemories();toast("Deleted "+result.deletedCount+" saved memories");await refreshMemories()}catch(error){toast(error.message||"Could not clear memories")}}
async function getOptInMemoryContext(query){if(get("nax-memory-ai","false")!=="true")return "";const bridge=nativeBridge();if(!bridge)return "";try{const search=String(query||"").trim().slice(0,1000);const result=search&&bridge.searchMemories?await bridge.searchMemories({query:search,limit:8}):await bridge.listMemories({limit:8});return (result.items||[]).map(function(item){return item.content}).join("\n---\n").slice(0,6000)}catch(error){toast("Saved memory could not be loaded; sending chat without it");return ""}}async function saveEncryptedMemory(){const field=document.getElementById("memory-input");const content=field.value.trim();if(!content){toast("Write something to remember first");return}const bridge=nativeBridge();if(!bridge){toast("Encrypted memory requires the native Android app");return}try{await bridge.saveMemory({content});field.value="";toast("Memory encrypted and saved on this device");await refreshMemories()}catch(error){toast(error.message||"Could not save memory")}}
async function deleteEncryptedMemory(id){const bridge=nativeBridge();if(!bridge||!id)return;if(!window.confirm("Delete this saved memory from this device?"))return;try{const result=await bridge.deleteMemory({id});toast(result.deleted?"Memory deleted":"Memory was not found");await refreshMemories()}catch(error){toast(error.message||"Could not delete memory")}}
async function readVisibleScreen(){const bridge=nativeBridge();if(!bridge){info("Read visible screen","This feature is available in the native Android APK after you enable Accessibility permission.");return}try{const result=await bridge.getVisibleScreenText();info("Visible screen text",result.text||"No readable screen labels were found. Password fields are excluded. The text is shown locally and is not sent to the AI automatically.")}catch(error){info("Read visible screen",error.message||"Enable NAX AI Accessibility first.")}}
async function setupAccessibility(){const bridge=window.Capacitor&&window.Capacitor.Plugins&&window.Capacitor.Plugins.NaxBridge;if(!bridge){info("Android phone control","This feature is available in the native Android APK. Install it, then open Android Accessibility Settings from this screen.");return}try{const state=await bridge.getStatus();if(state.enabled&&state.connected){info("Android phone control","Accessibility is enabled and the NAX service is connected. Actions still require explicit app-side invocation.");return}await bridge.openAccessibilitySettings();info("Enable NAX AI","Android Accessibility Settings opened. Find NAX AI, review its access disclosure, and enable it only when you want phone-control features.")}catch(error){info("Permission status",error.message||"Could not open Accessibility Settings.")}}

function taskStateLabel(state){return ({running:"RUNNING",awaiting_approval:"AWAITING APPROVAL",interrupted:"INTERRUPTED",review:"REVIEW RESULT",completed:"COMPLETED",failed:"FAILED",cancelled:"CANCELLED"})[state]||"QUEUED"}
function persistTaskHistory(){const bridge=nativeBridge();if(bridge&&bridge.saveTaskRecord){tasks.forEach(function(task){bridge.saveTaskRecord({id:task.id,payload:JSON.stringify(task),createdAt:task.createdAt}).catch(function(){toast("Encrypted task history could not be saved")})})}else{put("nax-task-history",JSON.stringify(tasks.slice(0,100)))}}
async function restoreTaskHistory(){const bridge=nativeBridge();let restored=[];try{if(bridge&&bridge.listTaskRecords){const result=await bridge.listTaskRecords({limit:50});restored=(result.items||[]).map(function(item){try{return JSON.parse(item.payload)}catch(error){return null}}).filter(Boolean)}else{const saved=JSON.parse(get("nax-task-history","[]"));restored=Array.isArray(saved)?saved.slice(0,50):[]}}catch(error){toast("Could not restore saved task history")}let interrupted=false;restored.forEach(function(task){if(task.state==="running"||task.state==="awaiting_approval"){task.state="interrupted";task.progress=0;task.detail="Interrupted when NAX was closed or stopped. No actions were resumed automatically. Review the task and start it again when ready.";task.updatedAt=Date.now();interrupted=true}});tasks.splice(0,tasks.length,...restored);if(interrupted)persistTaskHistory();renderTasks()}
function createTrackedTask(name,detail){const task={id:"nax-"+Date.now()+"-"+Math.random().toString(36).slice(2,8),name:String(name||"Task").slice(0,100),state:"running",progress:10,detail:String(detail||"Task started").slice(0,1200),createdAt:Date.now(),updatedAt:Date.now()};tasks.unshift(task);if(tasks.length>50)tasks.length=50;persistTaskHistory();renderTasks();return task.id}
function updateTrackedTask(id,state,detail,progress){const task=tasks.find(function(item){return item.id===id});if(!task)return;task.state=state;task.detail=String(detail||"").slice(0,1200);task.progress=Math.max(0,Math.min(100,Number(progress)||0));task.updatedAt=Date.now();persistTaskHistory();renderTasks()}
async function clearTaskHistory(){if(!window.confirm("Clear saved task history from this device?"))return;tasks.length=0;put("nax-task-history","[]");const bridge=nativeBridge();try{if(bridge&&bridge.clearTaskRecords)await bridge.clearTaskRecords()}catch(error){toast("Could not clear encrypted task history");return}renderTasks();toast("Task history cleared")}
function renderHomeTask(){const card=document.getElementById("home-task-card"),t=tasks[0];card.replaceChildren();if(!t){const icon=document.createElement("div");icon.className="task-icon";icon.textContent="✦";const info=document.createElement("div");info.className="task-info";const title=document.createElement("strong");title.textContent="No tracked tasks";const detail=document.createElement("p");detail.textContent="Start an AI or phone task to see its status here.";info.append(title,detail);const state=document.createElement("span");state.className="status-tag idle";state.textContent="IDLE";card.append(icon,info,state);return}const icon=document.createElement("div");icon.className="task-icon";icon.textContent=t.state==="completed"?"✓":t.state==="failed"?"!":"◌";const info=document.createElement("div");info.className="task-info";const title=document.createElement("strong");title.textContent=t.name;const detail=document.createElement("p");detail.textContent=t.detail;info.append(title,detail);const state=document.createElement("span");state.className="status-tag "+(t.state==="running"||t.state==="awaiting_approval"?"running":"idle");state.textContent=taskStateLabel(t.state);card.append(icon,info,state)}
function renderTasks(){const list=document.getElementById("task-list");document.getElementById("task-count").textContent=String(tasks.length);document.getElementById("task-active").textContent=String(tasks.filter(function(t){return t.state==="running"||t.state==="awaiting_approval"}).length);const approvals=document.getElementById("task-approval-count");if(approvals)approvals.textContent=String(tasks.filter(function(t){return t.state==="awaiting_approval"}).length);list.replaceChildren();if(!tasks.length){const empty=document.createElement("div");empty.className="empty-state";const symbol=document.createElement("span");symbol.textContent="✦";const title=document.createElement("strong");title.textContent="No tracked tasks yet";const detail=document.createElement("p");detail.textContent="AI requests, research and approved phone workflows will appear here.";empty.append(symbol,title,detail);list.appendChild(empty);renderHomeTask();return}tasks.forEach(function(t){const card=document.createElement("article");card.className="task-list-card";const head=document.createElement("div");head.className="task-list-head";const title=document.createElement("strong");title.textContent=t.name;const state=document.createElement("small");state.textContent=taskStateLabel(t.state);head.append(title,state);const track=document.createElement("div");track.className="progress-track";const fill=document.createElement("div");fill.className="progress-fill";fill.style.width=Math.max(0,Math.min(100,Number(t.progress)||0))+"%";track.appendChild(fill);const detail=document.createElement("p");detail.textContent=t.detail;const date=document.createElement("small");date.textContent=new Date(t.createdAt||Date.now()).toLocaleString();card.append(head,track,detail,date);list.appendChild(card)});renderHomeTask()}
async function analyzeCurrentScreen(){
  const base=backendUrl(),bridge=nativeBridge();
  if(!base){addBubble("Connect the secure NAX backend before using screen understanding.","bot");return}
  if(!bridge||!bridge.captureScreen){info("Screen understanding","Install the Android APK and enable NAX AI Accessibility. This feature requires Android 11 or newer.");return}
  const approved=window.confirm("NAX will capture the current phone screen and send that image to your configured AI provider. The screenshot may contain private chats, account details, passwords or one-time codes. Close sensitive screens first. Continue?");
  if(!approved)return;
  mood("thinking","capturing screen");
  try{
    const capture=await bridge.captureScreen();
    addBubble("Screen captured after your approval. Sending it for analysis…","bot");
    const response=await fetch(base+"/api/v1/vision/analyze",{
      method:"POST",headers:await backendAuthHeaders({"Content-Type":"application/json","Accept":"application/json"}),
      body:JSON.stringify({
        prompt:"Describe the visible screen and important interface labels. Explain safe next steps if relevant. Never repeat passwords, one-time codes, payment data or secrets visible in the image. Do not claim to have interacted with the phone.",
        imageBase64:capture.imageBase64,mimeType:capture.mimeType||"image/jpeg"
      })
    });
    const data=await response.json().catch(function(){return {}});
    if(!response.ok)throw new Error(data.error||("Screen analysis failed ("+response.status+")."));
    addBubble("Screen analysis:\n"+data.reply,"bot");
    mood("happy","screen analyzed");
  }catch(error){addBubble("Screen analysis failed: "+error.message,"bot");mood("idle","analysis error")}
}
async function requestPhonePlan(){
  const goal=window.prompt("What should NAX do on your Android phone?");
  if(!goal || goal.trim().length<3) return;
  const base=backendUrl();
  const bridge=nativeBridge();
  if(!base){addBubble("Connect the secure NAX backend in More before planning phone actions.","bot");return}
  if(!bridge){info("Android phone control","Install the native Android APK and enable NAX AI Accessibility before running approved device actions.");return}
  const trackedTaskId=createTrackedTask("Phone task","AI is preparing a limited, permission-gated action plan.");
  navigate("chat");
  addBubble("Phone task request: "+goal.trim(),"user");
  mood("thinking","planning");
  try{
    const status=await bridge.getStatus();
    if(!status.enabled || !status.connected) throw new Error("Enable NAX AI Accessibility in Android Settings first.");
    let screenContext=null;
    if(bridge.captureScreen && window.confirm(
      "Share a screenshot of the current phone screen with your configured AI provider so NAX can ground coordinates on visible controls? Close private chats, account details and any screen with codes first. NAX will block capture when a password or verification field is detected. Continue?"
    )){
      try{
        const capture=await bridge.captureScreen();
        screenContext={imageBase64:capture.imageBase64,mimeType:capture.mimeType||"image/jpeg"};
        addBubble("You approved screen sharing. NAX captured the current display for screenshot-grounded planning.","bot");
      }catch(captureError){
        const continueTextOnly=window.confirm(
          "NAX could not safely capture this screen: "+captureError.message+
          "\n\nContinue with a text-only plan? Coordinate taps will be disabled."
        );
        if(!continueTextOnly) throw new Error("Phone planning cancelled because screen capture was not approved.");
      }
    }
    const response=await fetch(base+"/api/v1/phone/plan",{
      method:"POST",
      headers:await backendAuthHeaders({"Content-Type":"application/json","Accept":"application/json"}),
      body:JSON.stringify(Object.assign({goal:goal.trim()},screenContext||{}))
    });
    const data=await response.json().catch(function(){return {}});
    if(!response.ok) throw new Error(data.error||("Planning failed ("+response.status+")."));
    const steps=Array.isArray(data.steps)?data.steps:[];
    if(!steps.length){
      addBubble("No safe supported action plan was created. Nothing was run.","bot");
      updateTrackedTask(trackedTaskId,"failed","No safe supported action plan was returned.",0);
      mood("idle","no safe plan");return;
    }
    const labels=steps.map(function(step,index){
      if(step.type==="launch_app") return String(index+1)+". Open "+step.packageName;
      if(step.type==="open_url") return String(index+1)+". Open HTTPS page "+step.url;
      if(step.type==="read_screen") return String(index+1)+". Read visible screen labels locally";
      if(step.type==="click_text") return String(index+1)+'. Tap visible label "'+step.text+'"';
      if(step.type==="tap_normalized") return String(index+1)+'. Tap "'+step.target+'" at normalized position ('+step.x+', '+step.y+')';
      if(step.type==="type_text") return String(index+1)+'. Type ordinary text into the currently focused field: "'+step.text+'"';
      if(step.type==="press_back") return String(index+1)+". Press Android Back";
      return String(index+1)+". Unsupported action";
    });
    addBubble("Proposed plan: "+data.summary+
      "\nScreen context: "+(data.usedScreenContext?"User-approved screenshot":"Text-only; coordinate taps disabled")+
      "\n"+labels.join("\n")+"\nNothing has run yet. Review and approve to continue.","bot");
    updateTrackedTask(trackedTaskId,"awaiting_approval","Action plan is ready. Waiting for your approval.",55);
    const approved=window.confirm(
      "NAX phone plan:\n\n"+data.summary+
      "\n\nScreen context: "+(data.usedScreenContext?"user-approved screenshot":"text-only")+
      "\n\n"+labels.join("\n")+"\n\nRun these actions now?"
    );
    if(!approved){
      addBubble("Plan cancelled. No device action was run.","bot");
      updateTrackedTask(trackedTaskId,"cancelled","You declined the plan. Nothing was run.",0);
      mood("happy","ready");return;
    }
    updateTrackedTask(trackedTaskId,"running","You approved the plan. Supported steps are running.",65);
    for(let index=0;index<steps.length;index++){
      const step=steps[index];
      if(step.type==="launch_app"){
        await bridge.launchApp({packageName:step.packageName});
        addBubble("Opened "+step.packageName,"bot");
      }else if(step.type==="open_url"){
        const result=await bridge.openUrl({url:step.url});
        if(!result.opened) throw new Error("Android did not open the requested HTTPS page.");
        addBubble("Opened "+step.url+" in the Android browser.","bot");
      }else if(step.type==="read_screen"){
        const screen=await bridge.getVisibleScreenText();
        addBubble("Visible screen text (shown locally only):\n"+(screen.text||"No readable labels found."),"bot");
      }else if(step.type==="click_text"){
        const result=await bridge.clickText({text:step.text});
        if(!result.accepted) throw new Error('Could not activate visible label "'+step.text+'".');
        addBubble('Activated visible label "'+step.text+'".',"bot");
      }else if(step.type==="tap_normalized"){
        if(!data.usedScreenContext) throw new Error("Coordinate taps require screenshot-grounded planning.");
        const result=await bridge.tapNormalized({x:step.x,y:step.y});
        if(!result.accepted) throw new Error('Could not tap the normalized location for "'+step.target+'".');
        addBubble('Tapped "'+step.target+'" using screen-scaled coordinates.',"bot");
      }else if(step.type==="type_text"){
        const result=await bridge.typeText({text:step.text});
        if(!result.accepted) throw new Error("No safe, focused, non-password input field was found.");
        addBubble("Entered ordinary text into the focused field. It was not sent.","bot");
      }else if(step.type==="press_back"){
        const result=await bridge.pressBack();
        if(!result.accepted) throw new Error("Android Back action was not accepted.");
        addBubble("Pressed Android Back.","bot");
      }else{
        throw new Error("Unsupported action stopped the plan.");
      }
    }
    addBubble("Approved steps finished. Check the phone to verify the result.","bot");
    updateTrackedTask(trackedTaskId,"completed","All approved supported steps returned successfully. Verify the result on your phone.",100);
    mood("success","steps executed");
  }catch(error){
    addBubble("Phone task stopped: "+error.message+"\nNo further steps were run.","bot");
    updateTrackedTask(trackedTaskId,"failed","Phone task stopped: "+error.message,0);
    mood("idle","task stopped");
  }
}
async function runResearch(){const query=window.prompt("What should NAX research?");if(!query||query.trim().length<3)return;const base=backendUrl();if(!base){navigate("chat");addBubble("Connect the secure NAX backend before starting research.","bot");return}const trackedTaskId=createTrackedTask("Research","Searching the web and preparing a source-backed answer.");navigate("chat");addBubble("Research: "+query.trim(),"user");mood("thinking","researching");try{const response=await fetch(base+"/api/v1/research",{method:"POST",headers:await backendAuthHeaders({"Content-Type":"application/json","Accept":"application/json"}),body:JSON.stringify({query:query.trim()})});const data=await response.json().catch(function(){return {}});if(!response.ok)throw new Error(data.error||("Research failed ("+response.status+")."));const citationText=(data.sources||[]).map(function(source,index){return "["+(index+1)+"] "+source.title+" — "+source.url}).join("\n");addBubble(data.summary+"\n\nSources\n"+citationText,"bot");updateTrackedTask(trackedTaskId,"completed","Research completed with "+(data.sources||[]).length+" source(s). Review the links in Chat.",100);mood("happy","research complete")}catch(error){addBubble("Research could not be completed: "+error.message,"bot");updateTrackedTask(trackedTaskId,"failed","Research failed: "+error.message,0);mood("idle","research error")}}
function startTask(name){setForm(taskForms[name]||"classic",false);if(name==="Research"){runResearch();return}const trackedTaskId=createTrackedTask(name,"Sending this request to the connected AI for a plan. No external action has run.");navigate("chat");sendChat("Help me with this task: "+name+". First create a plan and list the permissions or approvals needed. Do not claim you performed actions unless they were actually completed.",trackedTaskId)}
function info(title,copy){const overlay=document.createElement("div");overlay.className="info-dialog";overlay.innerHTML='<div class="info-box" role="dialog" aria-modal="true"><h3></h3><p></p><button type="button">Close</button></div>';overlay.querySelector("h3").textContent=title;overlay.querySelector("p").textContent=copy;overlay.querySelector("button").addEventListener("click",function(){overlay.remove()});overlay.addEventListener("click",function(e){if(e.target===overlay)overlay.remove()});document.body.appendChild(overlay)}
function speak(){if(!("speechSynthesis" in window)){toast("Speech output not supported");return}window.speechSynthesis.cancel();const u=new SpeechSynthesisUtterance("Hello! I am NAX, your personal AI companion.");u.rate=.92;u.pitch=1.02;u.onstart=function(){mood("speaking","speaking")};u.onend=function(){mood("happy","ready")};window.speechSynthesis.speak(u)}
document.addEventListener("click",function(event){const link=event.target.closest("a[data-nax-browser-url]");if(link){event.preventDefault();openBrowserLink(link.dataset.naxBrowserUrl);return}const b=event.target.closest("[data-action]");if(!b)return;const a=b.dataset.action;if(a==="navigate")navigate(b.dataset.screen);if(a==="morph-open")openMorph();if(a==="modal-close")closeMorph();if(a==="choose-form"){setForm(b.dataset.form,true);mood("happy","ready")}if(a==="theme")setTheme(b.dataset.theme,true);if(a==="quick-task")startTask(b.dataset.task);if(a==="speak")speak();if(a==="chat-suggestion"){navigate("chat");sendChat(b.dataset.text)}if(a==="clear-tasks")clearTaskHistory();if(a==="info")info(b.dataset.title,b.dataset.copy);if(a==="file-open")openFilePicker();if(a==="file-save-vault")savePendingFileToVault();if(a==="documents-refresh")refreshDocuments();if(a==="documents-clear")clearDocumentVault();if(a==="document-attach")attachStoredDocument(b.dataset.documentId);if(a==="document-delete")deleteStoredDocument(b.dataset.documentId);if(a==="configure-backend")openBackendConfig();if(a==="backend-close")closeBackendConfig();if(a==="backend-save")saveBackendConfig();if(a==="backend-disconnect")disconnectBackend();if(a==="accessibility-setup")setupAccessibility();if(a==="voice-input")startVoiceInput();if(a==="memory-save")saveEncryptedMemory();if(a==="reminder-schedule")scheduleNativeReminder();if(a==="reminder-cancel")cancelNativeReminder(b.dataset.reminderId);if(a==="memory-refresh")refreshMemories();if(a==="memory-clear-all")clearAllMemories();if(a==="memory-delete")deleteEncryptedMemory(b.dataset.memoryId);if(a==="local-model-prepare")prepareLocalModel();if(a==="local-model-unload")unloadLocalModel();if(a==="local-model-delete")deleteLocalModel();if(a==="read-screen")readVisibleScreen();if(a==="phone-plan")requestPhonePlan();if(a==="analyze-screen")analyzeCurrentScreen();if(a==="clear-chat")clearEncryptedChat()});
document.getElementById("chat-form").addEventListener("submit",function(e){e.preventDefault();sendChat(document.getElementById("chat-input").value)});document.getElementById("nax-file-input").addEventListener("change",function(e){readSelectedFile(e.target.files&&e.target.files[0]);e.target.value="";});
bot.addEventListener("click",openMorph);modal.addEventListener("click",function(e){if(e.target===modal)closeMorph()});backendModal.addEventListener("click",function(e){if(e.target===backendModal)closeBackendConfig()});document.addEventListener("keydown",function(e){if(e.key==="Escape"){closeMorph();closeBackendConfig()}});
document.getElementById("today-label").textContent=new Intl.DateTimeFormat(undefined,{weekday:"short",month:"short",day:"numeric"}).format(new Date()).toUpperCase();document.getElementById("memory-use-ai").checked=get("nax-memory-ai","false")==="true";document.getElementById("memory-use-ai").addEventListener("change",function(event){put("nax-memory-ai",event.target.checked?"true":"false");toast(event.target.checked?"Saved memory sharing enabled":"Saved memory sharing disabled")});const localModeCheckbox=document.getElementById("local-mode-enabled");if(localModeCheckbox){localModeCheckbox.checked=get("nax-ai-mode","cloud")==="local";localModeCheckbox.addEventListener("change",function(event){put("nax-ai-mode",event.target.checked?"local":"cloud");toast(event.target.checked?"Local on-device AI selected. Chat prompts will not be sent to the cloud.":"Cloud AI selected.")})}
setForm(get("nax-form","classic"),false);setTheme(get("nax-theme","neo"),false);renderTasks();restoreTaskHistory();restoreEncryptedChat();mood("happy","idle");
})();