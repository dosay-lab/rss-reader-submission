/* P2 UI uses the same authorized origin and original allowlist as P1. No storage writes. */
(function(root){
  'use strict';
  const R=root.RSS07,C=R.readContract,X=R.exploreCore;
  function createExploreUI({api,getStorage,config,showView,getView}){
    const $=id=>document.getElementById(id), active=()=>['genres','explore'].includes(getView());
    const node=(tag,text,cls)=>{const e=document.createElement(tag);if(text!==undefined)e.textContent=text;if(cls)e.className=cls;return e;};
    const button=(text,handler,disabled=false,token,context)=>{const e=node('button',text,'button');e.type='button';e.disabled=disabled;if(token)e.dataset.focusToken=token;if(context)e.setAttribute('aria-label',text+' / '+context);e.addEventListener('click',handler);return e;};
    const note=(text,warning=false)=>{const e=node('p',text,'note');e.dataset.kind=warning?'warning':'neutral';return e;};
    let focusHint=null,armed=null,attemptedOriginal=false,returnFocus=null,returnContext=null;
    const heading=()=>$(getView()==='genres'?'genres-heading':'explore-heading');
    const ctxKey=c=>[c.genreId,c.currentPage,c.relatedPage].join('/');
    const token=(region,a)=>'p2:article:'+region+':'+a.articleId;
    function validReturn(c){return X.validContext(c)&&['current','related'].includes(c.region)&&X.articleId(c.articleId);}
    function historyState(){try{return history.state;}catch(_){return null;}}
    function clearMarker(){try{const old=historyState();if(old&&Object.hasOwn(old,'rssP2Original')){const next={...old};delete next.rssP2Original;history.replaceState(next,'');return true;}}catch(_){}return false;}
    function rememberOriginal(e,a,region){
      if(!active()||getView()!=='explore'||session.state.busy||!session.state.data?.[region].items.includes(a)||document.visibilityState!=='visible'){e.preventDefault();return;}
      if(e.defaultPrevented||e.ctrlKey||e.metaKey||e.shiftKey||e.altKey||(e.button!==undefined&&e.button!==0))return;
      armed=null;attemptedOriginal=true;const c=session.state.confirmed;
      const marker={genreId:c.genreId,currentPage:c.currentPage,relatedPage:c.relatedPage,region,articleId:a.articleId};
      try{history.replaceState({...historyState(),rssP2Original:marker},'');armed={marker,version:session.state.data.catalogVersion,subscriptions:session.state.subscriptions};}catch(_){}
    }
    function fail(e){if(e.status===404)return 'このジャンルは現在選択できません。別のジャンルを選ぶか、元の閲覧へ戻れます。';if(e.status===409)return 'ジャンルカタログが変更されました。再確認してください。';if(e.status===503)return '現在の提供条件を確認できません。';if(e.code==='INVALID_RESPONSE')return '探索応答の内容を確認できません。';if(e.code==='TIMEOUT')return '確認時間内に応答がありませんでした。';return '探索の確認に失敗しました。';}
    const empty={NO_ELIGIBLE_ARTICLES:'現在表示可能な記事がありません。',PAGE_OUT_OF_RANGE:'このページには記事がありません。先頭へ戻れます。'};
    function rememberFocus(){const t=document.activeElement?.dataset.focusToken;if(t?.startsWith('p2:'))focusHint=t;}
    function focusByToken(t){return [...document.querySelectorAll('[data-focus-token]')].find(e=>e.dataset.focusToken===t&&!e.disabled);}
    function restoreFocus(s){
      if(s.busy||!active())return;
      if(returnFocus){const pending=returnFocus;returnFocus=null;focusHint=null;
        if(s.data&&document.activeElement===heading()&&s.data.catalogVersion===pending.version&&ctxKey(s.confirmed)===ctxKey(pending.marker)&&C.sameSubscriptions(pending.subscriptions,s.subscriptions))focusByToken('p2:article:'+pending.marker.region+':'+pending.marker.articleId)?.focus({preventScroll:true});
      }else if(focusHint){const t=focusHint;focusHint=null;if(document.activeElement===document.body)(focusByToken(t)||heading()).focus({preventScroll:true});}
    }
    function choose(id){focusHint=null;returnFocus=null;if(showView('explore')!==false)void session.select(id);}
    function listRow(text,warning=false){const li=node('li');li.append(note(text,warning));return li;}
    function renderRegion(s,region){
      const list=$(region+'-list'),pagination=$(region+'-pagination'),r=s.data?.[region];list.replaceChildren();pagination.replaceChildren();
      if(!r){list.append(listRow(s.busy?'現行条件を確認中です。':'記事は未確認です。',!s.busy));return;}
      if(!r.items.length)list.append(listRow(empty[r.listState]||'記事は未確認です。'));
      for(const a of r.items){
        const li=node('li',undefined,'article-card'),meta=node('div',undefined,'article-meta');meta.append(node('span',a.sourceName,'source-label'),node('span','#'+a.articleId,'id-tag'));
        const badge=node('span',session.badge(a.sourceId),'pill');badge.dataset.selected=String(badge.textContent==='購読済み');
        li.append(meta,badge,node('h4',a.title),node('p','配信日時：'+(a.publishedAt===null?'不明':a.publishedAt+'（UTC）'),'detail'),node('p','出典：'+(config.demo?'自作XML（実記事ではありません）':a.attributionText),'detail'));
        if(region==='related'){
          const labels=node('div',undefined,'related-labels');for(const id of a.relatedGenreIds){const target=s.data.relatedGenres.find(g=>g.genreId===id);labels.append(button(target.name+'へ',()=>choose(id),false,'p2:move:'+id+':'+a.articleId,'関連先 / 記事 #'+a.articleId));}li.append(labels);
        }
        const url=C.safeOriginal(a,config.origin,config.approvedOriginals);
        if(url){const link=node('a','原文を読む（同一タブ）','article-link');link.href=url;link.rel='noreferrer';link.referrerPolicy='no-referrer';link.dataset.focusToken=token(region,a);link.setAttribute('aria-label',link.textContent+' / '+(region==='current'?'現在':'関連')+' '+a.sourceName+' #'+a.articleId);if(a.linkOpenMode==='NEW_TAB'){link.target='_blank';link.rel='noopener noreferrer';link.textContent='国土交通省ウェブサイトで原文を読む（別タブ）';}else{link.addEventListener('click',e=>rememberOriginal(e,a,region));}li.append(link,note('提供元の原文ページへのリンクです。本文を本アプリへ取り込む操作ではありません。'));}
        else li.append(note('原文URLまたは遷移条件を確認できないため、リンクは表示しません。',true));
        list.append(li);
      }
      const p=r.page,ctx=region==='current'?'現在ジャンル':'関連ジャンル';
      pagination.append(button('先頭',()=>session.page(region,1),p===1,'p2:'+region+':first',ctx),button('前へ',()=>session.page(region,p-1),p===1,'p2:'+region+':prev',ctx),node('span',p+'ページ / 表示 '+r.items.length+'件','detail'),button('次へ',()=>session.page(region,p+1),!r.hasMore||p>=C.MAX_PAGE,'p2:'+region+':next',ctx));
    }
    function render(s){
      if(!active())return;rememberFocus();
      $('genres-panel').setAttribute('aria-busy',String(s.busy));$('explore-panel').setAttribute('aria-busy',String(s.busy));
      $('genres-refresh').disabled=s.busy;$('explore-refresh').disabled=s.busy;$('explore-previous').disabled=s.busy||!s.canBack;
      const genres=$('genre-list');genres.replaceChildren();
      $('genre-status').textContent=s.busy?'ジャンル確認中…':s.error?fail(s.error):s.catalog?s.catalog.genres.length+'件のジャンルを確認済み':'未確認';
      $('genre-status').dataset.kind=s.error?'warning':'neutral';
      if(s.catalog){for(const g of s.catalog.genres){const li=node('li');li.append(button(g.name,()=>choose(g.genreId),s.busy,'p2:genre:'+g.genreId,'ジャンルを選択'));genres.append(li);}if(!s.catalog.genres.length)genres.append(listRow('現在選択可能なジャンルがありません。'));}
      $('explore-heading').textContent=s.data?'ジャンル探索：'+s.data.currentGenre.name:'ジャンル探索';
      const confirmed=s.confirmed?.name||s.confirmed?.genreId||'未選択';
      $('explore-status').textContent=s.busy?'要求先：'+(s.requested?.genreId||'未選択')+' ／ 前回確認した起点：'+confirmed+'（記事を再確認中）':s.error?fail(s.error)+' 前回確認した起点：'+confirmed+'。記事は未確認です。':s.data?'現在地：'+s.data.currentGenre.name+' ／ '+(s.subscriptions?.ok?'購読設定を読取確認済み（表示用）':'購読設定は未確認。探索は利用できます。'):'探索結果は未確認です。';
      $('explore-status').dataset.kind=s.error?'warning':'neutral';
      const related=$('related-genres');related.replaceChildren();
      if(s.data){if(!s.data.relatedGenres.length)related.append(listRow('直接関連するジャンルはありません。'));for(const g of s.data.relatedGenres){const li=node('li');li.append(button(g.name+'へ',()=>choose(g.genreId),false,'p2:target:'+g.genreId,'直接関連ジャンル'),node('span',g.hasEligibleArticles?'記事あり':'現在表示可能な記事なし','detail'));related.append(li);}}
      renderRegion(s,'current');renderRegion(s,'related');restoreFocus(s);
    }
    const session=X.createSession({api,readS:()=>C.readSubscriptions(getStorage),onChange:render});
    const open=()=>{focusHint=null;returnFocus=null;returnContext=null;armed=null;attemptedOriginal=false;clearMarker();if(showView('genres')!==false)void session.open();};
    $('genres-back').addEventListener('click',()=>showView('articles'));
    $('explore-exit').addEventListener('click',()=>showView('articles'));
    $('explore-choose').addEventListener('click',open);
    $('genres-refresh').addEventListener('click',()=>session.open());
    $('explore-refresh').addEventListener('click',()=>session.refresh());
    $('explore-previous').addEventListener('click',()=>session.back());
    return Object.freeze({open,validReturn,hasMarker:()=>Boolean(historyState()?.rssP2Original),
      // A serialized marker is context only, never authority to enter P2.
      discardMarker(){clearMarker();armed=null;attemptedOriginal=false;returnFocus=null;returnContext=null;},
      prepareReturn(warmDeparture){const ctx=historyState()?.rssP2Original;
        const hadMarker=Boolean(ctx)||attemptedOriginal||Boolean(armed);const consumed=clearMarker();
        const trusted=warmDeparture&&getView()==='explore'&&consumed&&validReturn(ctx)&&armed&&ctxKey(ctx)===ctxKey(armed.marker)&&ctx.region===armed.marker.region&&ctx.articleId===armed.marker.articleId;
        returnFocus=null;focusHint=null;returnContext=null;
        if(trusted){returnFocus=armed;returnContext=ctx;if(document.visibilityState==='visible')heading().focus({preventScroll:true});}
        armed=null;attemptedOriginal=false;
        // Unverified return (including deletion failure) must not restore P2.
        return trusted?'trusted':hadMarker?'unverified':'ordinary';
      },
      resume(){if(!active()||document.visibilityState!=='visible')return;if(returnContext){const ctx=returnContext;returnContext=null;heading().focus({preventScroll:true});void session.restore(ctx);}else void session.refresh();},
      suspend(){session.suspend();focusHint=null;},
      leave(){clearMarker();returnContext=null;returnFocus=null;armed=null;attemptedOriginal=false;focusHint=null;session.leave();for(const id of ['genre-list','current-list','related-list','related-genres','current-pagination','related-pagination'])$(id).replaceChildren();$('genre-status').textContent='未確認';$('explore-status').textContent='未確認';},
      interact(){returnFocus=null;armed=null;},
      focusChanged(e){if(returnFocus&&e.target!==heading())returnFocus=null;}
    });
  }
  R.createExploreUI=createExploreUI;
})(globalThis);
