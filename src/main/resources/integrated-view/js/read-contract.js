/* D-052 strict P1 response validation. HTTPS checks are not a substitute for server rights review. */
(function(root){
 'use strict';const R=root.RSS07,C=R.core;
 const rules=Object.freeze({
  'SRC-01':Object.freeze({name:'\u30c7\u30b8\u30bf\u30eb\u5e81',attribution:'\u51fa\u5178\uff1a\u30c7\u30b8\u30bf\u30eb\u5e81',host:'www.digital.go.jp',mode:'SAME_TAB'}),
  'SRC-02':Object.freeze({name:'\u56fd\u571f\u4ea4\u901a\u7701',attribution:'\u51fa\u5178\uff1a\u56fd\u571f\u4ea4\u901a\u7701\u30a6\u30a7\u30d6\u30b5\u30a4\u30c8',host:'www.mlit.go.jp',mode:'NEW_TAB'}),
  'SRC-03':Object.freeze({name:'\u56fd\u7acb\u56fd\u4f1a\u56f3\u66f8\u9928 \u30ea\u30b5\u30fc\u30c1\u30fb\u30ca\u30d3',attribution:'\u51fa\u5178\uff1a\u56fd\u7acb\u56fd\u4f1a\u56f3\u66f8\u9928 \u30ea\u30b5\u30fc\u30c1\u30fb\u30ca\u30d3',host:'ndlsearch.ndl.go.jp',mode:'SAME_TAB',prefix:'/rnavi/'})
 });
 function must(ok){if(!ok)throw new C.ApiError(0,'INVALID_RESPONSE');}
 const rule=id=>Object.hasOwn(rules,id)?rules[id]:null;
 const version=v=>typeof v==='string'&&/^real-v1-[a-f0-9]{64}$/.test(v);
 const keys=(v,expected)=>v&&typeof v==='object'&&!Array.isArray(v)&&Object.keys(v).length===expected.length&&expected.every(k=>Object.hasOwn(v,k));
 const stateKeys=['sourceId','collectionState','lastOutcome','lastAttemptAt','lastSuccessAt','lastCompleteAt'];
 const articleKeys=['articleId','sourceId','sourceName','title','originalUrl','publishedAt','attributionText','linkOpenMode'];
 function checkedOriginal(a){
  const r=rule(a?.sourceId);if(!r||a.sourceName!==r.name||a.attributionText!==r.attribution||a.linkOpenMode!==r.mode)return null;
  const text=a.originalUrl;if(typeof text!=='string'||text.length>500||!/^[\x21-\x7e]+$/.test(text)||/[\\#]/.test(text)||/%(?:0[0-9a-f]|1[0-9a-f]|7f|5c|2f|2e)/i.test(text))return null;
  try{const u=new URL(text);if(u.protocol!=='https:'||u.hostname!==r.host||u.host!==r.host||u.username||u.password||u.hash||!text.startsWith('https://'+r.host+'/')||u.pathname.startsWith('//')||u.href!==text||(r.prefix&&!u.pathname.startsWith(r.prefix)))return null;return text;}catch(_){return null;}
 }
 function validateCatalog(raw){
  must(keys(raw,['catalogVersion','sources'])&&version(raw.catalogVersion)&&Array.isArray(raw.sources)&&raw.sources.length<=3);
  must(raw.sources.every(s=>keys(s,[...stateKeys,'name','selectable'])&&rule(s.sourceId)?.name===s.name));return C.validateCatalog(raw);
 }
 const normalized=v=>{const [whole,fraction='']=v.slice(0,-1).split('.');return whole+'.'+fraction.padEnd(9,'0');};
 function compare(a,b){if(a.publishedAt===null&&b.publishedAt!==null)return 1;if(b.publishedAt===null&&a.publishedAt!==null)return -1;if(a.publishedAt!==null&&b.publishedAt!==null){const x=normalized(a.publishedAt),y=normalized(b.publishedAt);if(x!==y)return x>y?-1:1;}const x=a.articleId,y=b.articleId;return x.length-y.length||(x===y?0:x<y?-1:1);}
 function validateArticles(raw,q,catalog){
  must(keys(raw,['catalogVersion','items','unavailableSourceIds','sourceStates','listState','page','pageSize','hasMore'])&&version(raw.catalogVersion));
  const result=C.validateArticles(raw,q,catalog);
  must(raw.sourceStates.every(s=>keys(s,stateKeys)&&rule(s.sourceId))&&raw.items.every(a=>keys(a,articleKeys)&&a.articleId.length<=19&&BigInt(a.articleId)<=9223372036854775807n&&a.title.length<=500&&checkedOriginal(a)!==null));
  const wanted=new Set(q.ids),visible=new Set(catalog.sources.map(s=>s.sourceId)),available=[...wanted].filter(id=>visible.has(id));
  must(result.sourceStates.length===available.length&&available.every(id=>result.sourceStates.some(s=>s.sourceId===id))&&result.unavailableSourceIds.length===wanted.size-available.length&&result.unavailableSourceIds.every(id=>!visible.has(id)));
  const count=result.items.length,end=(q.page-1)*q.pageSize+count,max=available.length*300;
  must(result.items.every((a,i)=>i===0||compare(result.items[i-1],a)<0)&&(!count||end<=max)&&(!result.hasMore||end<max&&q.page<C.MAX_PAGE));
  return result;
 }
 R.readContract=Object.freeze({...C,validateCatalog,validateArticles,checkedOriginal});
})(globalThis);

RSS07.readContract=Object.freeze({...RSS07.readContract,safeOriginal:(a)=>RSS07.realConfig?.demo?null:RSS07.readContract.checkedOriginal(a)});
