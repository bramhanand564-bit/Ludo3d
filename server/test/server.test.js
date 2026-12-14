const test=require("node:test");
const assert=require("node:assert/strict");
const {app}=require("../src/server");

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
      method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({messages:[]})
    });
    assert.equal(response.status,400);
  }finally{await new Promise(resolve=>server.close(resolve));}
});
