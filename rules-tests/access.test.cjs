const {test,before,after} = require("node:test");
const {readFileSync} = require("node:fs");
const {initializeTestEnvironment,assertSucceeds:ok,assertFails:no} = require("@firebase/rules-unit-testing");
const {doc,collection,getDoc,getDocs,setDoc,updateDoc,deleteDoc,query,where,limit,writeBatch,setLogLevel} = require("firebase/firestore");
const {ref,uploadBytes,getMetadata,deleteObject} = require("firebase/storage");
setLogLevel("silent");
let env, a,b,c,guest,anonymous;
const phone = "+910000000000";
const profile = id => ({id,name:id,age:25,isPhoneVerified:true,countryCode:"+91",phoneNumber:"0000000000",
  photos:[],isAccountDisabled:false,isOnboardingCompleted:true});
const card = id => ({id,name:id,age:25,isVerified:true,photos:[],latitude:18.5,longitude:73.8,isOnboardingCompleted:true});
const put=(db,path,data)=>setDoc(doc(db,path),data);
const read=(db,path)=>getDoc(doc(db,path));
const list=(db,path,...filters)=>getDocs(query(collection(db,path),...filters));
const auth=id=>env.authenticatedContext(id,{phone_number:phone});
before(async()=>{
  env=await initializeTestEnvironment({projectId:"demo-katkat",
    firestore:{host:"127.0.0.1",port:18080,rules:readFileSync("firestore.rules","utf8")},
    storage:{host:"127.0.0.1",port:19199,rules:readFileSync("storage.rules","utf8")}});
  await env.clearFirestore();
  await env.clearStorage();
  [a,b,c]=["a","b","c"].map(id=>auth(id).firestore());
  guest=env.unauthenticatedContext().firestore();
  anonymous=env.authenticatedContext("a").firestore();
  for(const [id,db] of [["a",a],["b",b],["c",c]])await ok(put(db,"users/"+id,profile(id)));
});
after(async()=>env?.cleanup());
test("private records, roles, age, verified number and collection queries",async()=>{
  await ok(read(a,"users/a"));
  for(const db of [guest,anonymous,b])await no(read(db,"users/a"));
  await no(list(a,"users"));
  await no(put(b,"users/a",profile("a")));
  for(const change of [{age:17},{id:"b"},{phoneNumber:"1234567890"},{isPremium:true},{isPhoneVerified:false}]){
    await no(updateDoc(doc(a,"users/a"),change));
  }
  await ok(updateDoc(doc(a,"users/a"),{bio:"Hi"}));
  for(const path of ["_katkatSmsLimits/x","unknown/x","users/a/subscription/current","users/a/payments/x","users/b/notifications/x"]){
    await no(put(a,path,{admin:true}));
  }
  await no(read(b,"deleted_accounts/a"));
  await no(read(a,"_katkatSmsLimits/x"));
});
test("discovery uses a bounded index and checked individual profiles",async()=>{
  const batch=writeBatch(a);
  batch.set(doc(a,"discovery_profiles/a"),card("a"));
  batch.set(doc(a,"discovery_index/a"),{updatedAt:1});
  await ok(batch.commit());
  await ok(list(b,"discovery_index",limit(60)));
  await no(list(b,"discovery_index"));
  await no(list(b,"discovery_profiles"));
  await ok(read(b,"discovery_profiles/a"));
  await no(read(guest,"discovery_profiles/a"));
  for(const change of [{phone:"secret"},{latitude:18.564},{age:19},{isVerified:false}]){
    await no(updateDoc(doc(a,"discovery_profiles/a"),change));
  }
  await ok(updateDoc(doc(a,"users/a"),{isAccountDisabled:true}));
  await no(read(b,"discovery_profiles/a"));
  await ok(updateDoc(doc(a,"users/a"),{isAccountDisabled:false}));
});
test("matches require mutual likes, private messages reject forgery, blocking cuts off access",async()=>{
  const like=(fromUserId,toUserId)=>({fromUserId,toUserId,timestamp:1,isSuperLike:false});
  const match={id:"a_b",user1Id:"a",user2Id:"b",users:["a","b"],matchedTimestamp:3};
  await no(put(c,"likes/a_b",like("a","b")));
  await ok(put(a,"likes/a_b",like("a","b")));
  await ok(list(b,"likes",where("toUserId","==","b")));
  await no(read(c,"likes/a_b"));
  await no(put(a,"matches/a_b",match));
  await ok(put(b,"likes/b_a",like("b","a")));
  await ok(put(b,"matches/a_b",match));
  await ok(list(a,"matches",where("users","array-contains","a")));
  const message={id:"m",conversationId:"conv_a_b",participants:["a","b"],senderId:"a",recipientId:"b",
    text:"sample",photoUri:null,isRead:false};
  const path="chats/conv_a_b/messages/m";
  await no(put(b,path,message));
  await ok(put(a,path,message));
  await ok(list(b,"chats/conv_a_b/messages"));
  await no(read(c,path));
  await no(updateDoc(doc(a,path),{isRead:true}));
  await no(updateDoc(doc(b,path),{text:"modified"}));
  await ok(updateDoc(doc(b,path),{isRead:true}));
  await ok(put(b,"blocks/b_a",{fromUserId:"b",blockedUserId:"a",timestamp:2}));
  await ok(list(a,"blocks",where("blockedUserId","==","a")));
  await no(deleteDoc(doc(a,"blocks/b_a")));
  await no(read(a,path));
  await no(read(b,"discovery_profiles/a"));
  await no(put(a,"likes/a_b",like("a","b")));
  await ok(deleteDoc(doc(b,"matches/a_b")));
});
test("reports are private and cannot be closed by the reporter",async()=>{
  const report={id:"r",reportingUserId:"b",reportedUserId:"a",reason:"spam",status:"PENDING_REVIEW"};
  await no(put(c,"reports/r",report));
  await ok(put(b,"reports/r",report));
  await no(read(a,"reports/r"));
  await no(updateDoc(doc(b,"reports/r"),{status:"closed"}));
});
test("private photo upload, MIME type, size, ownership and deletion",async()=>{
  const path="users/a/photos/12345678-1234-1234-1234-123456789abc.jpg";
  const owner=ref(auth("a").storage(),path);
  const other=ref(auth("b").storage(),path);
  const upload=(file,size=10,contentType="image/jpeg")=>uploadBytes(file,new Uint8Array(size),{contentType});
  await no(upload(other));
  await no(upload(owner,10,"text/plain"));
  await no(upload(owner,5242881));
  await ok(upload(owner));
  await ok(getMetadata(owner));
  await no(getMetadata(other));
  await no(getMetadata(ref(env.unauthenticatedContext().storage(),path)));
  await no(deleteObject(other));
  await ok(deleteObject(owner));
});
