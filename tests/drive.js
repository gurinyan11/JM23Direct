// Run with node tests/drive.js. No API calls.
const fs=require('fs'), crypto=require('crypto'), assert=require('assert'),vm=require('vm');
const code=fs.readFileSync(__dirname+'/../macrodroid/DirectArchive.gs','utf8');
let messages=[], files=[], properties=new Map(), released=0;
const me='direct@example.invalid', digest=b=>crypto.createHash('sha256').update(b).digest();
const iter=items=>{let n=0;return {hasNext:()=>n<items.length,next:()=>items[n++]};};
const root={
    getFoldersByName:()=>iter([root]),
    getFilesByName:name=>iter(files.filter(f=>f.name===name)),
    createFile:blob=>{
        const f={name:blob.name,getSize:()=>blob.getBytes().length,getBlob:()=>blob};
        files.push(f);
        return f;
    }
};
const env={
    Session:{getEffectiveUser:()=>({getEmail:()=>me})},
    LockService:{getScriptLock:()=>({tryLock:()=>true,releaseLock:()=>released++})},
    Utilities:{DigestAlgorithm:{SHA_256:1},computeDigest:(t,b)=>Array.from(new Int8Array(digest(b)))},
    PropertiesService:{getScriptProperties:()=>({
        getProperty:k=>properties.get(k),setProperty:(k,v)=>properties.set(k,v)})},
    DriveApp:{getRootFolder:()=>root},
    GmailApp:{search:()=>[{getMessages:()=>messages}]}
};
vm.runInNewContext(code,env);
const msg=(id,content,from=me)=>{
    const bytes=Buffer.from(content);
    const name='JM23Direct_'+digest('data').toString('hex')+'.tar.gz';
    const blob={name,getName:()=>name,getBytes:()=>bytes,copyBlob:()=>blob,setName:()=>blob};
    return {getId:()=>id,getFrom:()=>from,getTo:()=>me,getAttachments:()=>[blob],
        getSubject:()=>'[JM23Direct] Weekly Archive '+name};
};
messages=[msg('a','data'),msg('b','data'),msg('c','data','ignore@example.invalid')];
env.collectDirect(); env.collectDirect();
assert.strictEqual(files.length,1);
assert.strictEqual(properties.size,2);
messages=[msg('d','bad')];
assert.throws(env.collectDirect,/未回収/);
assert.strictEqual(properties.size,2);
assert.strictEqual(released,3);
console.log('Drive simulation: hash verification, sender, duplicate and lock OK');
