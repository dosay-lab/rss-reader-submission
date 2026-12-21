/* LEVEL02 candidate contract and read-only exploration state. No browser I/O on import. */
(function(root){
  'use strict';
  const R=root.RSS07,C=R.readContract;
  const states=new Set(['ITEMS','NO_ELIGIBLE_ARTICLES','PAGE_OUT_OF_RANGE']);
  const obj=v=>v!==null&&typeof v==='object'&&!Array.isArray(v);
  const text=(v,max=2048)=>typeof v==='string'&&v.trim().length>0&&v.length<=max;
  const version=v=>text(v,128);
  const id=v=>C.isId(v);
  const articleId=v=>typeof v==='string'&&/^[1-9][0-9]{0,18}$/.test(v);
  const validSize=n=>Number.isInteger(n)&&n>=1&&n<=C.MAX_PAGE_SIZE;
  const requireContract=ok=>{if(!ok)throw new C.ApiError(0,'INVALID_RESPONSE');};
  function date(v){
    if(v===null)return true;
    if(typeof v!=='string'||!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d{1,9})?Z$/.test(v))return false;
    const ms=Date.parse(v);return Number.isFinite(ms)&&new Date(ms).toISOString().slice(0,19)===v.slice(0,19);
  }
  // Match Java Instant ordering without losing sub-millisecond precision.
  function normalizedDate(v){const body=v.slice(0,-1),[whole,fraction='']=body.split('.');return whole+'.'+fraction.padEnd(9,'0');}
  function compareArticles(a,b){
    if(a.publishedAt===null&&b.publishedAt!==null)return 1;
    if(b.publishedAt===null&&a.publishedAt!==null)return -1;
    if(a.publishedAt!==null&&b.publishedAt!==null){const x=normalizedDate(a.publishedAt),y=normalizedDate(b.publishedAt);if(x!==y)return x>y?-1:1;}
    const x=a.articleId,y=b.articleId;return x.length-y.length||(x===y?0:x<y?-1:1);
  }
  function genre(g){requireContract(obj(g)&&id(g.genreId)&&text(g.name,100)&&g.selectable===true);return {genreId:g.genreId,name:g.name,selectable:true};}
  function catalog(raw){
    requireContract(obj(raw)&&version(raw.catalogVersion)&&Array.isArray(raw.genres)&&raw.genres.length<=12);
    const genres=Array.from(raw.genres,genre),seen=new Set(genres.map(g=>g.genreId));requireContract(seen.size===genres.length);
    return {catalogVersion:raw.catalogVersion,genres};
  }
  function makeQuery(q){
    if(!obj(q)||!id(q.genreId)||!version(q.version)||!C.validPage(q.currentPage)||!C.validPage(q.relatedPage)||!validSize(q.pageSize))throw new C.ApiError(0,'INVALID_REQUEST');
    return new URLSearchParams({genreId:q.genreId,catalogVersion:q.version,currentPage:String(q.currentPage),relatedPage:String(q.relatedPage),pageSize:String(q.pageSize)}).toString();
  }
  function article(a){
    requireContract(obj(a)&&articleId(a.articleId)&&['SRC-01','SRC-02','SRC-03'].includes(a.sourceId)&&text(a.sourceName,200)&&text(a.title,500)&&typeof a.originalUrl==='string'&&a.originalUrl.length<=2048&&date(a.publishedAt)&&text(a.attributionText,500)&&['SAME_TAB','NEW_TAB'].includes(a.linkOpenMode)&&C.checkedOriginal(a)!==null);
    return {articleId:a.articleId,sourceId:a.sourceId,sourceName:a.sourceName,title:a.title,originalUrl:a.originalUrl,publishedAt:a.publishedAt,attributionText:a.attributionText,linkOpenMode:a.linkOpenMode};
  }
  function validate(raw,q,cat){
    makeQuery(q);requireContract(obj(raw)&&version(raw.catalogVersion));
    if(raw.catalogVersion!==cat.catalogVersion||raw.catalogVersion!==q.version)throw new C.ApiError(409,'CATALOG_CHANGED');
    const known=new Map(cat.genres.map(g=>[g.genreId,g]));const currentGenre=genre(raw.currentGenre);
    requireContract(currentGenre.genreId===q.genreId&&known.get(q.genreId)?.name===currentGenre.name&&Array.isArray(raw.relatedGenres)&&raw.relatedGenres.length<=12);
    const targets=new Map();for(const g of raw.relatedGenres){requireContract(obj(g)&&g.genreId!==q.genreId&&known.has(g.genreId)&&g.name===known.get(g.genreId).name&&typeof g.hasEligibleArticles==='boolean'&&!targets.has(g.genreId));targets.set(g.genreId,{genreId:g.genreId,name:g.name,hasEligibleArticles:g.hasEligibleArticles});}
    const articles=new Map();
    function region(r,page,related){
      requireContract(obj(r)&&Array.isArray(r.items)&&r.items.length<=q.pageSize&&states.has(r.listState)&&r.page===page&&r.pageSize===q.pageSize&&typeof r.hasMore==='boolean');
      requireContract((r.items.length>0)===(r.listState==='ITEMS')&&(!r.hasMore||r.items.length===q.pageSize&&page<C.MAX_PAGE)&& (r.listState!=='PAGE_OUT_OF_RANGE'||page>1));
      // This candidate's server bounds the whole eligible set to 900 reviewed articles.
      const end=(page-1)*q.pageSize+r.items.length;
      requireContract(r.listState!=='ITEMS'||end<=900);
      requireContract(!r.hasMore||end<900);
      const seen=new Set();const items=Array.from(r.items,a=>{
        const dto=article(a);requireContract(!seen.has(dto.articleId));seen.add(dto.articleId);
        const signature=JSON.stringify(dto);requireContract(!articles.has(dto.articleId)||articles.get(dto.articleId)===signature);articles.set(dto.articleId,signature);
        if(!related)return dto;
        requireContract(Array.isArray(a.relatedGenreIds)&&a.relatedGenreIds.length>0&&a.relatedGenreIds.length<=targets.size);
        const ids=Array.from(a.relatedGenreIds);requireContract(new Set(ids).size===ids.length&&ids.every(g=>targets.get(g)?.hasEligibleArticles===true));
        return {...dto,relatedGenreIds:ids};
      });
      requireContract(items.every((a,i)=>i===0||compareArticles(items[i-1],a)<0));
      if(related){
        const reachable=[...targets.values()].filter(g=>g.hasEligibleArticles).map(g=>g.genreId);
        requireContract(r.listState!=='NO_ELIGIBLE_ARTICLES'||reachable.length===0);
        requireContract(r.listState==='NO_ELIGIBLE_ARTICLES'||reachable.length>0);
        // Only the complete first page can prove all reachable relations have an item.
        if(page===1&&!r.hasMore)requireContract(reachable.every(g=>items.some(a=>a.relatedGenreIds.includes(g))));
      }
      return {items,listState:r.listState,page:r.page,pageSize:r.pageSize,hasMore:r.hasMore};
    }
    const current=region(raw.current,q.currentPage,false),related=region(raw.related,q.relatedPage,true);
    requireContract(articles.size<=900);
    return {catalogVersion:raw.catalogVersion,currentGenre,current,related,relatedGenres:[...targets.values()]};
  }
  const context=(genreId,currentPage=1,relatedPage=1)=>({genreId,currentPage,relatedPage});
  function validContext(v){return obj(v)&&id(v.genreId)&&C.validPage(v.currentPage)&&C.validPage(v.relatedPage);}
  // State carries only an explicitly selected context and bounded in-memory return targets.
  // S is observed read-only; it is never sent in an exploration request or modified here.
  function createSession({api,readS,onChange=()=>{}}){
    let seq=0,active=null,stack=[],pendingAction=null,state={view:'genres',busy:false,catalog:null,confirmed:null,requested:null,data:null,error:null,subscriptions:null,canBack:false};
    const emit=patch=>{state={...state,...patch,canBack:stack.length>0};onChange(state);};
    function cancel(){++seq;active?.abort();active=null;}
    function observed(){try{return readS();}catch(_){return {ok:false,ids:[]};}}
    async function load(target,action){
      cancel();const n=seq,ctl=new AbortController();active=ctl;const live=()=>n===seq&&!ctl.signal.aborted;
      const old=state.confirmed;pendingAction=action;
      emit({view:target?'explore':'genres',busy:true,catalog:null,requested:target,data:null,error:null,subscriptions:null});
      const before=observed();
      try{
        for(let attempt=0;attempt<2;attempt++){
          const cat=catalog(await api.genres(ctl.signal));if(!live())return false;
          if(!target){stack=[];pendingAction=null;emit({catalog:cat,confirmed:null,requested:null,data:null,busy:false,subscriptions:null});return true;}
          if(!cat.genres.some(g=>g.genreId===target.genreId))throw new C.ApiError(404,'GENRE_NOT_AVAILABLE');
          const q={...target,version:cat.catalogVersion,pageSize:20};
          try{
            const raw=await api.explore(q,ctl.signal);if(!live())return false;
            const data=validate(raw,q,cat);const after=observed();
            // A failure or change in S does not block exploration; the badge becomes unconfirmed.
            const subscriptions=C.sameSubscriptions(before,after)?after:null;
            if(action==='move'&&old&&old.genreId!==target.genreId){stack.push(old);if(stack.length>12)stack.shift();}
            if(action==='back')stack.pop();
            if(action==='start'||action==='cold')stack=[];pendingAction=null;
            emit({catalog:cat,confirmed:{...context(target.genreId,target.currentPage,target.relatedPage),name:data.currentGenre.name},requested:null,data,busy:false,subscriptions,error:null});return true;
          }catch(e){if(!live())return false;if(e.status===409&&e.code==='CATALOG_CHANGED'&&attempt===0)continue;throw e;}
        }
      }catch(e){if(live())emit({busy:false,data:null,catalog:null,subscriptions:null,error:e instanceof C.ApiError?e:new C.ApiError(0,'NETWORK_ERROR')});return false;}
      return false;
    }
    return Object.freeze({get state(){return state;},
      open(){stack=[];emit({confirmed:null,requested:null});return load(null,'start');},
      select(genreId){if(!id(genreId))return Promise.resolve(false);return load(context(genreId),state.view==='genres'?'start':'move');},
      page(region,page){if(!state.confirmed||!C.validPage(page)||!['current','related'].includes(region)||!state.data||state.busy)return Promise.resolve(false);return load({...state.confirmed,[region+'Page']:page},'page');},
      back(){if(state.busy||!stack.length)return Promise.resolve(false);return load(stack.at(-1),'back');},
      refresh(){const t=state.view==='explore'?(state.requested||state.confirmed):null;return load(t,pendingAction||'refresh');},
      restore(ctx){if(!validContext(ctx))return this.open();const target=context(ctx.genreId,ctx.currentPage,ctx.relatedPage);return load(target,state.confirmed?.genreId===ctx.genreId?'refresh':'cold');},
      suspend(){cancel();emit({busy:false,data:null,catalog:null,subscriptions:null,error:null});},
      leave(){cancel();stack=[];pendingAction=null;emit({view:'genres',busy:false,catalog:null,confirmed:null,requested:null,data:null,error:null,subscriptions:null});},
      badge(sourceId){const s=state.subscriptions;return !s?.ok||s.corrupt?.some(c=>c.id===sourceId)||s.unknownVersions?'購読未確認':s.ids.includes(sourceId)?'購読済み':'未購読';}
    });
  }
  R.exploreCore=Object.freeze({catalog,makeQuery,validate,validContext,articleId,createSession});
})(globalThis);
