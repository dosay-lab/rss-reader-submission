/* UI controller. Shared by the real draft and the separate, in-memory demo. */
(function(){
  'use strict';
  const R=window.RSS07, C=R.readContract;
  const $=id=>document.getElementById(id);
  const mock=document.body.dataset.mode==='mock';
  const config=mock?{enabled:true,origin:R.mock.origin,approvedOriginals:R.mock.originals}:R.realConfig;
  function el(tag,text,cls){const node=document.createElement(tag);if(text!==undefined)node.textContent=text;if(cls)node.className=cls;return node;}
  function button(text,action,disabled=false,token,context){const b=el('button',text,'button');b.type='button';b.disabled=disabled;if(token)b.dataset.focusToken=token;if(context)b.setAttribute('aria-label',text+' / '+context);b.addEventListener('click',action);return b;}
  function note(text,kind='neutral'){const p=el('p',text,'note');p.dataset.kind=kind;return p;}
  function listNote(text,kind='neutral'){const li=el('li');li.append(note(text,kind));return li;}
  const collectionLabels={NOT_FETCHED:'未取得',RUNNING:'取得中',IDLE:'待機中',STOPPED:'停止中',UNAVAILABLE:'利用不可',UNKNOWN:'状態未確認'};
  const outcomeLabels={SUCCESS:'成功',EMPTY:'正常空',PARTIAL:'部分成功',FAILED:'失敗',REJECTED:'拒否',UNCHANGED:'変更なし',INTERRUPTED:'中断',UNKNOWN:'結果未確認'};
  const listLabels={NO_SELECTION:'情報源を選んで購読してください。',NO_AVAILABLE_SOURCES:'現在利用可能な購読情報源がありません。',NO_ELIGIBLE_ARTICLES:'現在表示可能な記事がありません。',PAGE_OUT_OF_RANGE:'このページには記事がありません。先頭ページへ戻れます。'};
  function stamp(v){return v===null?'不明／未記録':v+'（UTC）';}
  function errorLabel(error){if(error.status===503)return '現在の提供条件またはデータを確認できません（503）。';if(error.status===400)return '要求が受理されませんでした（400）。接続条件を確認してください。';if(error.status===409&&error.code==='CATALOG_CHANGED')return 'カタログが再度変更されました。手動で再照合してください。';if(error.code==='INVALID_RESPONSE')return '応答が想定する試作契約と一致しません。';if(error.code==='INVALID_REQUEST')return '購読ID数または要求範囲が試作上限を超えています。選択は切り捨てません。';if(error.code==='TIMEOUT')return '応答が確認時間内に完了しませんでした。';return '通信または応答の確認に失敗しました。';}
  // UI-01/02 are logical views, not routes or subscription operations.
  let view='articles',focusToken=null,pendingOriginalFocus=null,originalArmed=false,exploration=null;
  const p2View=v=>v==='genres'||v==='explore';
  const headingFor=v=>$(({articles:'articles-heading',sources:'sources-heading',genres:'genres-heading',explore:'explore-heading'})[v]);
  const tokenView=t=>/^(article:|page:|article-state:)/.test(t)?'articles':'sources';
  function showView(next,moveFocus=true){
    const previous=view;
    if(p2View(next)&&!exploration)return false;
    // Let any already-started explicit P1 subscription action finish before leaving P1.
    if(p2View(next)&&!p2View(previous)){
      if(mutating)return false;
      suspend();
    }
    view=['articles','sources','genres','explore'].includes(next)?next:'articles';
    focusToken=null;pendingOriginalFocus=null;originalArmed=false;
    $('articles-panel').hidden=view!=='articles';$('sources-panel').hidden=view!=='sources';
    $('genres-panel').hidden=view!=='genres';$('explore-panel').hidden=view!=='explore';
    $('subscription-status').hidden=p2View(view);$('operation').hidden=p2View(view);
    $('nav-articles').setAttribute('aria-current',view==='articles'?'page':'false');
    $('nav-sources').setAttribute('aria-current',view==='sources'?'page':'false');
    $('nav-genres').setAttribute('aria-current',p2View(view)?'page':'false');
    if(moveFocus)headingFor(view).focus({preventScroll:true});
    if(p2View(previous)&&!p2View(view)){exploration.leave();resume(state.page);}
    return true;
  }
  $('nav-articles').addEventListener('click',()=>showView('articles'));
  $('nav-sources').addEventListener('click',()=>showView('sources'));
  $('choose-sources').addEventListener('click',()=>showView('sources'));
  $('back-articles').addEventListener('click',()=>showView('articles'));
  showView('articles',false);
  if(!config?.enabled||(!mock&&location.origin!==config.origin)){
    $('mode-label').textContent='接続停止中';
    $('storage-status').textContent='未読取';$('catalog-status').textContent='未接続';$('article-status').textContent='未取得';
    $('source-list').replaceChildren(listNote('実API接続は無効です。学校の必要許可、原本・固定原文URL・静的配信経路を照合するまで、接続もlocalStorage操作も行いません。','warning'));
    $('article-list').replaceChildren(listNote('実API接続は停止中です。このファイルは実API接続用のコード案です。模擬版は別ファイルです。','warning'));
    $('refresh').disabled=true;$('nav-genres').disabled=true;return;
  }
  const mem=mock?R.mock.createMemoryStorage():null;
  const getStorage=mock?mem.getStorage:()=>window.localStorage;
  const api=mock?R.mock.createMockApi():R.createHttpApi();
  let seq=0,active=null,mutating=false,pendingRefresh=false,lastSnapshot=null,mockOriginToken=null,suspended=!mock&&document.visibilityState==='hidden';
  const state={busy:false,snapshot:null,catalog:null,selection:null,data:null,page:1,storageStatus:'未読取',catalogStatus:'未取得',articleStatus:'未取得',error:'',action:null,reconciled:false};
  if(!mock){exploration=R.createExploreUI({api,getStorage,config,showView,getView:()=>view});$('nav-genres').addEventListener('click',()=>exploration.open());}
  else $('nav-genres').disabled=true;
  function controlsDisabled(){return suspended||state.busy||mutating||!state.snapshot?.ok||!state.catalog;}
  function rememberFocus(){const t=document.activeElement?.dataset.focusToken;if(t&&tokenView(t)===view&&!$('reader').hidden)focusToken=t;}
  function focusTarget(token){
    if($('reader').hidden||tokenView(token)!==view)return;
    return [...document.querySelectorAll('[data-focus-token]')].find(e=>e.dataset.focusToken===token&&!e.disabled);
  }
  function restoreFocus(){
    if(p2View(view))return;
    if(state.busy||mutating||pendingRefresh||suspended||$('reader').hidden)return;
    if(pendingOriginalFocus){
      const ctx=pendingOriginalFocus;pendingOriginalFocus=null;focusToken=null;
      // A cold return cannot establish the previous version. Never restore its link speculatively.
      if(view==='articles'&&document.activeElement===headingFor('articles')&&state.data&&!state.reconciled&&
        ctx.version===state.catalog?.catalogVersion&&ctx.page===state.data.page&&C.sameSubscriptions(ctx.snapshot,state.snapshot)){
        focusTarget(ctx.token)?.focus({preventScroll:true});
      }
      return;
    }
    if(!focusToken)return;
    const token=focusToken;focusToken=null;
    if(document.activeElement!==document.body)return;
    (focusTarget(token)||headingFor(view)).focus({preventScroll:true});
  }
  // An explicit user interaction during reconciliation takes precedence over automatic return focus.
  document.addEventListener('focusin',e=>{exploration?.focusChanged(e);if(pendingOriginalFocus&&e.target!==headingFor('articles'))pendingOriginalFocus=null;});
  document.addEventListener('pointerdown',()=>{exploration?.interact();pendingOriginalFocus=null;originalArmed=false;});
  document.addEventListener('keydown',()=>{exploration?.interact();pendingOriginalFocus=null;originalArmed=false;});
  function collectionDetails(src,confirmed,prefix){
    const current=confirmed||src;
    const details=el('details');const summary=el('summary','取込日時の詳細');
    summary.setAttribute('aria-label','取込日時の詳細 / '+src.name+' ('+src.sourceId+')');
    summary.dataset.focusToken=prefix+src.sourceId;
    details.append(summary,el('p','最終試行：'+stamp(current.lastAttemptAt),'detail'),el('p','最終成功：'+stamp(current.lastSuccessAt),'detail'),el('p','最終完全成功：'+stamp(current.lastCompleteAt),'detail'));
    return [el('p','手動取込状態：'+(collectionLabels[current.collectionState]||'状態未確認'),'detail'),
      el('p','直近結果：'+(current.lastOutcome===null?'未実施':outcomeLabels[current.lastOutcome]||'結果未確認'),'detail'),
      el('p',confirmed?'記事一覧確認時の手動取込状態（IF-02）':'情報源一覧確認時の状態（IF-01）','detail'),details];
  }
  function renderCollectionSummary(ready){
    const list=$('collection-list');list.replaceChildren();
    if(!state.snapshot?.ok){list.append(listNote('購読設定が未確認のため、取得状況も確認できません。'));return;}
    if(!state.catalog||!state.selection){list.append(listNote('情報源・提供条件を確認できません。取得状況は未確認です。'));return;}
    if(!ready)list.append(listNote('記事の提供条件は未確認です。以下は情報源一覧確認時の手動取込状態です。','warning'));
    else if(state.data?.listState==='ITEMS')list.append(listNote('現行条件を確認済みの保存記事を表示中。取得試行結果とは別です。'));
    if(!state.selection.known.length){
      list.append(listNote(state.snapshot.ids.length||state.snapshot.corrupt.length||state.snapshot.unknownVersions?'確認可能な購読先がありません。保存設定を確認してください。':'購読した情報源がありません。'));return;
    }
    if(state.selection.old.length)list.append(listNote('現在確認できない保存済み購読先があります。設定は保持します。','warning'));
    for(const src of state.catalog.sources.filter(x=>state.selection.known.includes(x.sourceId))){
      const confirmed=ready?state.data.sourceStates.find(x=>x.sourceId===src.sourceId):null;
      const row=el('li',undefined,'collection-row');row.append(el('h4',src.name+' ('+src.sourceId+')'),...collectionDetails(src,confirmed,'article-state:'));
      if(ready&&state.data.unavailableSourceIds.includes(src.sourceId))row.append(note('記事の提供は現在確認できません。','warning'));
      list.append(row);
    }
  }
  function render(){
    rememberFocus();
    $('storage-status').textContent=state.storageStatus;$('catalog-status').textContent=state.catalogStatus;$('article-status').textContent=state.articleStatus;
    $('refresh').disabled=mutating;
    $('nav-genres').disabled=mock||mutating;
    $('sources-panel').setAttribute('aria-busy',String(state.busy));$('articles-panel').setAttribute('aria-busy',String(state.busy));
    $('operation').replaceChildren(...(state.action?[note(state.action.message,state.action.kind==='confirmed'?'success':'warning')]:[]));
    $('catalog-detail').textContent=state.catalog?'版：'+state.catalog.catalogVersion:'';
    const ready=!state.error&&!state.busy&&!mutating&&!pendingRefresh&&!suspended&&Boolean(state.data);
    $('choose-sources').hidden=!(ready&&state.data.listState==='NO_SELECTION'&&state.snapshot?.ok&&!state.snapshot.ids.length&&!state.snapshot.corrupt.length&&!state.snapshot.unknownVersions);
    renderCollectionSummary(ready);
    const sources=$('source-list'),extras=$('special-settings'),list=$('article-list'),pager=$('pagination');
    sources.replaceChildren();extras.replaceChildren();list.replaceChildren();pager.replaceChildren();
    if(!state.catalog)sources.append(listNote(state.busy?'カタログを確認中です。':'現行カタログ未確認。',state.busy?'neutral':'warning'));
    else if(!state.catalog.sources.length)sources.append(listNote('現在表示可能な情報源がありません。'));
    else for(const src of state.catalog.sources){
      const li=el('li',undefined,'source-card');const header=el('div',undefined,'source-title');header.append(el('h3',src.name),el('span',src.sourceId,'id-tag'));li.append(header);
      const saved=state.snapshot?.ok&&state.snapshot.ids.includes(src.sourceId),corrupt=state.snapshot?.ok&&state.snapshot.corrupt.some(c=>c.id===src.sourceId);
      const label=!state.snapshot?.ok?'購読未確認':corrupt?'設定破損':saved?'購読済み':src.selectable?'未購読':'新規選択不可';
      const pill=el('span',label,'pill');pill.dataset.selected=String(Boolean(saved));li.append(pill);
      if(!src.selectable&&saved)li.append(note('新規購読は停止中。既存設定は保持します。'));
      const confirmed=ready?state.data.sourceStates.find(s=>s.sourceId===src.sourceId):null;
      li.append(...collectionDetails(src,confirmed,'source-state:'));
      const op={kind:saved?'remove':'add',id:src.sourceId};
      li.append(button(saved?'購読を解除':'購読する',()=>change(op),controlsDisabled()||corrupt||(!saved&&!src.selectable),'source:'+src.sourceId,src.name+' ('+src.sourceId+')'));sources.append(li);
    }
    if(state.snapshot?.ok){
      if(state.selection?.old.length){const sec=el('div',undefined,'special');sec.append(el('h3','現在利用できない保存設定'),note('設定は自動削除しません。必要な場合だけ解除してください。'));for(const id of state.selection.old){const row=el('div',undefined,'special-row');row.append(el('span',id),button('解除',()=>change({kind:'remove',id}),controlsDisabled(),'old:'+id,id));sec.append(row);}extras.append(sec);}
      if(state.snapshot.corrupt.length){const sec=el('div',undefined,'special');sec.append(el('h3','破損した設定'),note('正常な購読とは分けて扱います。削除は対象キーのみです。','warning'));state.snapshot.corrupt.forEach((c,i)=>{const row=el('div',undefined,'special-row');row.append(el('span',c.id||'無効なID（'+(i+1)+'）'),button('この破損設定を削除',()=>{if(window.confirm('この破損設定だけを削除しますか？'))change({kind:'clean',key:c.key,observedValue:c.observedValue});},controlsDisabled(),'corrupt:'+i,c.id||String(i+1)));sec.append(row);});extras.append(sec);}
      if(state.snapshot.unknownVersions)extras.append(note('未対応の保存版：'+state.snapshot.unknownVersions+'件。自動変更しません。','warning'));
    }else if(lastSnapshot)extras.append(note('前回の確認済み購読は'+lastSnapshot.ids.length+'件でした。現在値ではありません。','warning'));
    $('selection-count').textContent=state.snapshot?.ok?(state.snapshot.ids.length+'件（現行カタログ一致 '+(state.selection?state.selection.known.length:'未確認')+'件）'):'不明';
    if(state.error)list.append(listNote(state.error,'warning'));
    else if(state.busy||mutating||pendingRefresh)list.append(listNote('現行条件を確認しています。記事リンクは確認完了後に表示します。'));
    else if(!state.data)list.append(listNote('一覧未確認。'));
    else{
      if(state.data.unavailableSourceIds.length)list.append(listNote('提供を確認できない購読ID：'+state.data.unavailableSourceIds.join('、')+'。保存設定は変更しません。','warning'));
      if(state.data.listState==='NO_SELECTION'&&state.snapshot.ids.length>0)list.append(listNote('保存済み設定に現行カタログ一致のIDがありません。設定の整理をご確認ください。'));
      else if(state.data.listState==='NO_SELECTION'&&(state.snapshot.corrupt.length||state.snapshot.unknownVersions))list.append(listNote('確認できた有効購読はありません。破損または未対応版の設定を別に確認してください。','warning'));
      else if(state.data.listState!=='ITEMS')list.append(listNote(listLabels[state.data.listState]||'一覧未確認。'));
      for(const a of state.data.items){
        const li=el('li',undefined,'article-card');const top=el('div',undefined,'article-meta');top.append(el('span',a.sourceName,'source-label'),el('span','#'+a.articleId,'id-tag'));li.append(top,el('h3',a.title),el('p','配信日時：'+(a.publishedAt===null?'不明':stamp(a.publishedAt)),'detail'),el('p','出典：'+(config.demo?'自作XML（実記事ではありません）':a.attributionText),'detail'));
        const url=C.safeOriginal(a,config.origin,config.approvedOriginals);
        if(url){if(mock)li.append(button('模擬原文を見る',()=>showMockOriginal(a),false,'article:'+a.articleId,a.sourceName+' #'+a.articleId));else{const link=el('a','原文を読む（同一タブ）','article-link');link.href=url;link.rel='noreferrer';link.referrerPolicy='no-referrer';link.dataset.focusToken='article:'+a.articleId;link.setAttribute('aria-label',link.textContent+' / '+a.sourceName+' #'+a.articleId);if(a.linkOpenMode==='NEW_TAB'){link.target='_blank';link.rel='noopener noreferrer';link.textContent='国土交通省ウェブサイトで原文を読む（別タブ）';}else{link.addEventListener('click',e=>rememberOriginal(e,a));}li.append(link,note('提供元の原文ページへのリンクです。本文を本アプリへ取り込む操作ではありません。'));}}
        else li.append(note('原文URLまたは遷移条件を確認できないため、リンクは表示しません。','warning'));
        list.append(li);
      }
      const p=state.data.page;
      pager.append(button('先頭',()=>refresh(1),p===1,'page:first'),button('前へ',()=>refresh(p-1),p===1,'page:prev'),el('span',p+'ページ / 表示 '+state.data.items.length+'件','detail'),button('次へ',()=>refresh(p+1),!state.data.hasMore||p>=C.MAX_PAGE,'page:next'));
    }
    if(state.reconciled)$('catalog-detail').append(document.createTextNode(' ／ 版変更後に再照合済み'));
    restoreFocus();
  }
  function checkAction(snapshot,op){
    if(!op||state.action?.kind!=='confirmed')return;
    const result=state.action;const present=snapshot.ids.includes(result.key.slice(C.KEY_PREFIX.length))||snapshot.corrupt.some(c=>c.key===result.key);
    if(!snapshot.ok||(result.expected==='1'&&!snapshot.ids.includes(result.key.slice(C.KEY_PREFIX.length)))||(result.expected===null&&present))state.action={kind:'uncertain',message:'読戻し後の設定を再確認できませんでした。自動再送しません。'};
  }
  function applySnapshot(snapshot,op){
    state.snapshot=snapshot;checkAction(snapshot,op);
    if(!snapshot.ok){state.selection=null;state.storageStatus='読取不能・現在値不明';state.articleStatus='未確認';state.error='購読設定を確認できないため、一覧取得と設定変更を停止しました。';return false;}
    lastSnapshot=snapshot;state.storageStatus=snapshot.corrupt.length||snapshot.unknownVersions?'一部要確認':'読取確認済み';
    state.selection=C.reconcile(snapshot,state.catalog);return true;
  }
  async function load(page,op=null){
    if(!C.validPage(page))page=1;
    const id=++seq;active?.abort();const ctl=new AbortController();active=ctl;
    const current=()=>id===seq&&!ctl.signal.aborted&&!suspended;
    const priorIds=lastSnapshot?.ids.join('\n');
    Object.assign(state,{busy:true,snapshot:null,catalog:null,selection:null,data:null,page,storageStatus:'復元中',catalogStatus:'確認中',articleStatus:'確認中',error:'',reconciled:false});
    if(op)state.action={kind:'pending',message:'操作対象と現在の設定を確認中です。'};
    render();let opDone=false,catalogRetry=0,storageRetry=0;
    try{
      // At most one retry per cause, at most three article requests in total.
      for(let attempt=0;attempt<3;attempt++){
        if(!current())return;
        state.snapshot=C.readSubscriptions(getStorage);
        if(state.snapshot.ok){lastSnapshot=state.snapshot;state.storageStatus=state.snapshot.corrupt.length||state.snapshot.unknownVersions?'一部要確認':'読取確認済み';}
        else state.storageStatus='読取不能・現在値不明';
        try{
          const raw=await api.sources(ctl.signal);if(!current())return;
          state.catalog=C.validateCatalog(raw);state.catalogStatus='確認済み';
        }catch(e){if(!current())return;state.catalogStatus='確認不能';state.catalog=null;state.selection=null;throw e;}
        // Re-read after the asynchronous catalog call; no stale S snapshot for mutation.
        state.snapshot=C.readSubscriptions(getStorage);
        if(op&&!opDone){state.action=C.mutateSubscription(getStorage,state.snapshot,state.catalog,op);opDone=true;state.snapshot=C.readSubscriptions(getStorage);}
        if(!applySnapshot(state.snapshot,op))return;
        if(op||(priorIds!==undefined&&priorIds!==state.snapshot.ids.join('\n')))page=1;
        const request={ids:state.selection.known,version:state.catalog.catalogVersion,page,pageSize:20};C.makeQuery(request);
        state.page=page;state.articleStatus='確認中';render();
        try{
          const raw=await api.articles(request,ctl.signal);if(!current())return;
          const candidate=C.validateArticles(raw,request,state.catalog);
          const before=state.snapshot,after=C.readSubscriptions(getStorage);
          if(!applySnapshot(after,op))return;
          if(!C.sameSubscriptions(before,after)){
            state.data=null;page=1;
            if(storageRetry++===0)continue;
            state.articleStatus='確認不能';state.error='取得中に購読設定が再度変化しました。手動で再照合してください。';return;
          }
          state.data=candidate;state.articleStatus='確認済み';state.reconciled=catalogRetry>0;
          if(!mock){try{history.replaceState({...history.state,rss07Page:page},'');}catch(_){/* navigation state not guaranteed */}}
          return;
        }catch(error){
          if(!current())return;
          if(error.status===409&&error.code==='CATALOG_CHANGED'&&catalogRetry===0){catalogRetry++; state.data=null;state.catalog=null;state.selection=null;state.catalogStatus='版変更・再照合中';page=1;continue;}
          if(error.status===409){state.catalog=null;state.selection=null;state.catalogStatus='再照合が必要';}throw error;
        }
      }
    }catch(error){if(!current())return;state.data=null;state.articleStatus='確認不能';state.error=errorLabel(error);}
    finally{if(current()){if(op&&!opDone)state.action={kind:'blocked',message:'現在の条件を確認できず、操作は実施しませんでした。'};state.busy=false;render();}}
  }
  function refresh(page=1){if(p2View(view)||suspended)return;if(mutating){pendingRefresh=true;return;}pendingRefresh=false;void load(page);}
  function suspend(){if(p2View(view)){exploration?.suspend();return;}suspended=true;pendingRefresh=false;++seq;active?.abort();state.data=null;state.busy=true;state.articleStatus='未確認';if(state.action?.kind==='pending')state.action={kind:'blocked',message:'表示が中断されたため操作を実施しませんでした。'};render();}
  function resume(page){if(p2View(view)){exploration?.resume();return;}suspended=!mock&&document.visibilityState==='hidden';if(!suspended)refresh(page);}
  async function change(op){if(controlsDisabled())return;mutating=true;pendingRefresh=false;try{await load(1,op);}finally{mutating=false;if(pendingRefresh){pendingRefresh=false;refresh(1);}else render();}}
  function readHistory(){try{return history.state;}catch(_){return null;}}
  function rememberOriginal(e,a){
    if(e.defaultPrevented||e.ctrlKey||e.metaKey||e.shiftKey||e.altKey||(e.button!==undefined&&e.button!==0))return;
    if(view!=='articles'||suspended||state.busy||mutating||pendingRefresh||!state.data?.items.includes(a)){e.preventDefault();return;}
    originalArmed=false;
    try{history.replaceState({...readHistory(),rss07Original:{articleId:a.articleId,view:'articles',page:state.page}},'');originalArmed=true;}catch(_){/* Safe heading fallback when history cannot be written. */}
  }
  function validReturn(ctx){return ctx&&typeof ctx.articleId==='string'&&/^[1-9][0-9]*$/.test(ctx.articleId)&&ctx.view==='articles'&&C.validPage(ctx.page);}
  function beginReturn(ctx,explicit=false){
    const priorPage=state.page,priorVersion=state.catalog?.catalogVersion,priorSnapshot=lastSnapshot;
    const activeElement=document.activeElement;
    const mayFocus=explicit||activeElement===document.body||activeElement===headingFor('articles')||activeElement?.dataset.focusToken==='article:'+ctx?.articleId;
    showView('articles',false);
    if(mayFocus){
      headingFor('articles').focus({preventScroll:true});
      if(validReturn(ctx)&&ctx.page===priorPage&&priorVersion&&priorSnapshot?.ok){
        pendingOriginalFocus={token:'article:'+ctx.articleId,page:ctx.page,version:priorVersion,snapshot:priorSnapshot};
      }
    }
  }
  function showMockOriginal(a){mockOriginToken={articleId:a.articleId,view:'articles',page:state.page};focusToken=null;$('reader').hidden=true;$('mock-original').hidden=false;$('mock-original-title').textContent=a.title;$('mock-original-body').textContent='これは説明用の自作模擬原文です。実際の06原文への遷移・通信は行いません。';$('mock-back').focus();}
  $('refresh').addEventListener('click',()=>refresh(1));
  if(mock){
    $('mode-label').textContent='模擬プレビュー（実接続なし）';$('mock-tools').hidden=false;
    $('mock-scenario').addEventListener('change',e=>{api.setScenario(e.target.value);refresh(1);});
    $('mock-fault').addEventListener('change',e=>{mem.setFault(e.target.value);refresh(1);});
    $('mock-seed').addEventListener('click',()=>{mem.seedCorrupt();refresh(1);});
    $('mock-reset').addEventListener('click',()=>{mem.clearForDemo();refresh(1);});
    $('mock-back').addEventListener('click',()=>{$('mock-original').hidden=true;$('reader').hidden=false;const ctx=mockOriginToken;mockOriginToken=null;beginReturn(ctx,true);refresh(validReturn(ctx)?ctx.page:1);});
    refresh(1);
  }else{
    $('mode-label').textContent='C0限定・実API接続用';
    const restoredPage=()=>C.validPage(readHistory()?.rss07Page)?readHistory().rss07Page:1;
    // pageshow is the navigation return boundary; ordinary tab visibility is not a history return.
    const coldBack=()=>{try{return window.performance?.getEntriesByType?.('navigation')?.[0]?.type==='back_forward';}catch(_){return false;}};
    // Old/cold P2 markers cannot authorize entry, even on back_forward.
    const staleP2=exploration.hasMarker();
    if(staleP2){exploration.discardMarker();if(document.visibilityState==='visible')headingFor('articles').focus({preventScroll:true});}
    let awaitingReturn=Boolean(readHistory()?.rss07Original)||coldBack(),returnWhenVisible=false,returnContext=null,returnPage=1,p2Departed=false;
    function reconcileReturn(persisted){
      if(p2View(view)){
        awaitingReturn=false;returnWhenVisible=false;returnContext=null;
        const disposition=exploration.prepareReturn(p2Departed&&persisted===true);p2Departed=false;
        if(disposition==='unverified'){
          showView('articles',document.visibilityState==='visible'); // leave invalidates local P2 authority
        }else if(document.visibilityState==='visible')exploration.resume();
        return;
      }
      p2Departed=false;
      if(exploration.hasMarker())exploration.discardMarker(); // never switch from P1 due to a marker
      const old=readHistory(),ctx=old?.rss07Original;
      // Consume once; if marker deletion fails or no original click was observed, do not restore a link.
      let consumed=false;
      if(old&&Object.hasOwn(old,'rss07Original')){try{const next={...old};delete next.rss07Original;history.replaceState(next,'');consumed=true;}catch(_){/* Safe heading fallback. */}}
      const trusted=originalArmed&&consumed&&validReturn(ctx)?ctx:null;originalArmed=false;
      awaitingReturn=false;returnPage=validReturn(ctx)?ctx.page:restoredPage();
      if(document.visibilityState==='hidden'){returnWhenVisible=true;returnContext=trusted;return;}
      beginReturn(trusted);resume(returnPage);
    }
    window.addEventListener('pageshow',e=>{if(awaitingReturn||e?.persisted)reconcileReturn(e?.persisted);else if(suspended&&!returnWhenVisible)resume(restoredPage());});
    window.addEventListener('pagehide',()=>{p2Departed=p2View(view);awaitingReturn=true;pendingOriginalFocus=null;suspend();});
    document.addEventListener('visibilitychange',()=>{
      if(document.visibilityState!=='visible'){suspend();return;}
      if(awaitingReturn)return; // wait for pageshow; do not consume/overwrite the return context early
      if(p2View(view)){exploration.resume();return;}
      if(returnWhenVisible){const ctx=returnContext;returnWhenVisible=false;returnContext=null;beginReturn(ctx);resume(returnPage);return;}
      resume(restoredPage());
    });
    window.addEventListener('storage',e=>{if(!awaitingReturn&&!returnWhenVisible&&(e.key===null||e.key.startsWith(C.PREFIX))){if(p2View(view))exploration.resume();else refresh(1);}});
    if(!awaitingReturn)refresh(restoredPage());
  }
})();
