/* Real adapter: GET-only, relative paths, same origin, no mock fallback. */
(function(root){
  'use strict';
  const {ApiError,makeQuery}=root.RSS07.core;
  function createHttpApi() {
    async function request(path,signal) {
      const ctl=new AbortController();
      let timedOut=false;
      const cancel=()=>ctl.abort();
      if(signal?.aborted) cancel(); else signal?.addEventListener('abort',cancel,{once:true});
      const timer=setTimeout(()=>{timedOut=true;ctl.abort();},10000);
      try {
        const response=await fetch(path,{method:'GET',mode:'same-origin',credentials:'omit',cache:'no-store',redirect:'error',referrerPolicy:'no-referrer',headers:{Accept:'application/json'},signal:ctl.signal});
        const mime=(response.headers.get('Content-Type')||'').split(';')[0].trim().toLowerCase();
        const json=mime==='application/json'||mime==='application/problem+json';
        if(!response.ok){
          let code='UNKNOWN_ERROR';
          if(json){try{const body=await response.json();if(body && typeof body.code==='string' && /^[A-Z_]{1,64}$/.test(body.code))code=body.code;}catch(_){/* fixed message only */}}
          throw new ApiError(response.status,code);
        }
        if(response.status!==200||mime!=='application/json')throw new ApiError(0,'INVALID_RESPONSE');
        try{return await response.json();}catch(_){throw new ApiError(0,'INVALID_RESPONSE');}
      }catch(error){
        if(timedOut)throw new ApiError(0,'TIMEOUT');
        if(error instanceof ApiError)throw error;
        throw new ApiError(0,signal?.aborted?'ABORTED':'NETWORK_ERROR');
      }finally{clearTimeout(timer);signal?.removeEventListener('abort',cancel);}
    }
    return Object.freeze({sources:signal=>request('/api/v1/sources',signal),articles:(query,signal)=>request('/api/v1/articles?'+makeQuery(query),signal),
      genres:signal=>request('/api/v1/genres',signal),explore:(query,signal)=>request('/api/v1/explore?'+root.RSS07.exploreCore.makeQuery(query),signal)});
  }
  root.RSS07.createHttpApi=createHttpApi;
})(globalThis);
