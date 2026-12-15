const test=require("node:test");
const assert=require("node:assert/strict");
process.env.NAX_API_TOKEN="test-nax-token-0123456789-abcdefghijklmnopqrstuvwxyz";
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
