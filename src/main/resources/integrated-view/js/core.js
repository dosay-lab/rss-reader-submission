/* RSS07: shared contract and state helpers. No browser I/O at import. */
(function (root) {
  'use strict';
  const NS = root.RSS07 = root.RSS07 || {};
  const PREFIX = 'rss-reader:d059:subscription:';
  const KEY_PREFIX = PREFIX + 'v1:';
  const MAX_IDS = 32, MAX_PAGE = 3000, MAX_PAGE_SIZE = 50;
  const COLLECTION = new Set(['NOT_FETCHED','RUNNING','IDLE','STOPPED','UNAVAILABLE']);
  const OUTCOMES = new Set(['SUCCESS','EMPTY','PARTIAL','FAILED','REJECTED','UNCHANGED','INTERRUPTED']);
  const LIST = new Set(['NO_SELECTION','NO_AVAILABLE_SOURCES','NO_ELIGIBLE_ARTICLES','PAGE_OUT_OF_RANGE','ITEMS']);
  class ApiError extends Error {
    constructor(status, code) { super(code); this.name = 'ApiError'; this.status = status; this.code = code; }
  }
  function requireContract(ok) { if (!ok) throw new ApiError(0, 'INVALID_RESPONSE'); }
  const isObject = v => v !== null && typeof v === 'object' && !Array.isArray(v);
  const isId = v => typeof v === 'string' && /^[A-Za-z0-9_-]{1,64}$/.test(v);
  const isArticleId = v => typeof v === 'string' && /^[1-9][0-9]*$/.test(v);
  const isText = v => typeof v === 'string' && v.trim().length > 0;
  const validPage = n => Number.isInteger(n) && n >= 1 && n <= MAX_PAGE;
  const validPageSize = n => Number.isInteger(n) && n >= 1 && n <= MAX_PAGE_SIZE;
  function isDate(v) {
    if (v === null) return true;
    if (typeof v !== 'string' || !/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d{1,9})?Z$/.test(v)) return false;
    const time = Date.parse(v);
    return Number.isFinite(time) && new Date(time).toISOString().slice(0,19) === v.slice(0,19);
  }
  function isVersion(v) { return isText(v) && v.length <= 128; }
  function readState(row) {
    requireContract(isObject(row) && isId(row.sourceId) && isText(row.collectionState));
    requireContract(row.lastOutcome === null || isText(row.lastOutcome));
    for (const key of ['lastAttemptAt','lastSuccessAt','lastCompleteAt']) requireContract(isDate(row[key]));
    // Unknown enums remain explicitly unknown, never mapped to success/empty.
    return {sourceId: row.sourceId, collectionState: COLLECTION.has(row.collectionState) ? row.collectionState : 'UNKNOWN',
      lastOutcome: row.lastOutcome === null || OUTCOMES.has(row.lastOutcome) ? row.lastOutcome : 'UNKNOWN',
      lastAttemptAt: row.lastAttemptAt, lastSuccessAt: row.lastSuccessAt, lastCompleteAt: row.lastCompleteAt};
  }
  function validateCatalog(raw) {
    requireContract(isObject(raw) && isVersion(raw.catalogVersion) && Array.isArray(raw.sources));
    const seen = new Set();
    const sources = raw.sources.map(row => {
      const s = readState(row);
      requireContract(isText(row.name) && typeof row.selectable === 'boolean' && !seen.has(s.sourceId));
      seen.add(s.sourceId);
      return {...s, name: row.name, selectable: row.selectable};
    });
    return {catalogVersion: raw.catalogVersion, sources};
  }
  function makeQuery({ids, version, page = 1, pageSize = 20}) {
    if (!Array.isArray(ids) || ids.length > MAX_IDS || ![...ids].every(isId) ||
        !validPage(page) || !validPageSize(pageSize) || (ids.length && !isVersion(version))) {
      throw new ApiError(0, 'INVALID_REQUEST');
    }
    const query = new URLSearchParams();
    for (const id of new Set(ids)) query.append('sourceId', id);
    if (ids.length) query.set('catalogVersion', version);
    query.set('page', String(page)); query.set('pageSize', String(pageSize));
    return query.toString();
  }
  function validateArticles(raw, request, catalog) {
    requireContract(isObject(raw) && isVersion(raw.catalogVersion));
    if (raw.catalogVersion !== catalog.catalogVersion) throw new ApiError(409, 'CATALOG_CHANGED');
    requireContract(Array.isArray(raw.items) && Array.isArray(raw.unavailableSourceIds) && Array.isArray(raw.sourceStates));
    requireContract(LIST.has(raw.listState) && raw.page === request.page && raw.pageSize === request.pageSize && typeof raw.hasMore === 'boolean');
    requireContract(raw.items.length <= request.pageSize);
    const requested = new Set(request.ids);
    const visible = new Map(catalog.sources.map(s => [s.sourceId,s]));
    const unavailable = new Set();
    for (const id of raw.unavailableSourceIds) {
      requireContract(isId(id) && requested.has(id) && !unavailable.has(id)); unavailable.add(id);
    }
    const available = [...requested].filter(id => !unavailable.has(id));
    requireContract(available.every(id => visible.has(id)));
    const stateIds = new Set();
    const sourceStates = raw.sourceStates.map(row => {
      const s = readState(row);
      requireContract(requested.has(s.sourceId) && visible.has(s.sourceId) && !stateIds.has(s.sourceId));
      stateIds.add(s.sourceId); return s;
    });
    const seen = new Set();
    const items = raw.items.map(a => {
      requireContract(isObject(a) && isArticleId(a.articleId) && !seen.has(a.articleId));
      requireContract(isId(a.sourceId) && requested.has(a.sourceId) && visible.has(a.sourceId) && !unavailable.has(a.sourceId));
      requireContract(isText(a.sourceName) && a.sourceName === visible.get(a.sourceId).name && isText(a.title));
      requireContract(typeof a.originalUrl === 'string' && isDate(a.publishedAt) && isText(a.attributionText) && isText(a.linkOpenMode));
      seen.add(a.articleId);
      return {articleId:a.articleId,sourceId:a.sourceId,sourceName:a.sourceName,title:a.title,originalUrl:a.originalUrl,
        publishedAt:a.publishedAt,attributionText:a.attributionText,linkOpenMode:a.linkOpenMode};
    });
    requireContract((raw.listState === 'ITEMS') === (items.length > 0));
    requireContract((raw.listState === 'NO_SELECTION') === (requested.size === 0));
    requireContract((raw.listState === 'NO_AVAILABLE_SOURCES') === (requested.size > 0 && available.length === 0));
    requireContract(!raw.hasMore || items.length === request.pageSize);
    requireContract(raw.listState !== 'PAGE_OUT_OF_RANGE' || request.page > 1);
    requireContract(items.length > 0 || !raw.hasMore);
    requireContract(requested.size > 0 || (!items.length && !unavailable.size && !stateIds.size));
    return {catalogVersion:raw.catalogVersion,items,unavailableSourceIds:[...unavailable],sourceStates,
      listState:raw.listState,page:raw.page,pageSize:raw.pageSize,hasMore:raw.hasMore};
  }
  function keyFor(id) { if (!isId(id)) throw new Error('INVALID_ID'); return KEY_PREFIX + id; }
  function readSubscriptions(getStorage) {
    try {
      const storage = getStorage();
      const count = storage.length;
      if (!Number.isSafeInteger(count) || count < 0) throw new Error('INVALID_STORAGE_LENGTH');
      const ids = [], corrupt = [], keys = new Set(); let unknownVersions = 0;
      for (let i = 0; i < count; i++) {
        const key = storage.key(i);
        if (typeof key !== 'string' || keys.has(key)) throw new Error('STORAGE_CHANGED');
        keys.add(key);
        if (!key.startsWith(PREFIX)) continue;
        if (!key.startsWith(KEY_PREFIX)) { unknownVersions++; continue; }
        const id = key.slice(KEY_PREFIX.length);
        const value = storage.getItem(key);
        if (value === null) throw new Error('STORAGE_CHANGED');
        if (isId(id) && value === '1') ids.push(id);
        else corrupt.push({key, id: isId(id) ? id : null, observedValue:value});
      }
      if (storage.length !== count) throw new Error('STORAGE_CHANGED');
      return {ok:true,ids:ids.sort(),corrupt,unknownVersions};
    } catch (_) { return {ok:false,ids:[],corrupt:[],unknownVersions:0}; }
  }
  // Equality of two finite observations; not an atomic localStorage snapshot.
  function sameSubscriptions(a,b) {
    if (!a?.ok || !b?.ok || a.unknownVersions !== b.unknownVersions || a.ids.length !== b.ids.length || a.corrupt.length !== b.corrupt.length) return false;
    return a.ids.every((id,i)=>id===b.ids[i]) && a.corrupt.every(c=>b.corrupt.some(x=>x.key===c.key && x.observedValue===c.observedValue));
  }
  function reconcile(snapshot,catalog) {
    if (!snapshot.ok || !catalog) return null;
    const visible = new Set(catalog.sources.map(s => s.sourceId));
    return {known:snapshot.ids.filter(id => visible.has(id)),old:snapshot.ids.filter(id => !visible.has(id))};
  }
  function mutateSubscription(getStorage,snapshot,catalog,op) {
    if (!snapshot.ok || !catalog) return {kind:'blocked',message:'設定・カタログを確認できないため変更しませんでした。'};
    let key, expected, observedValue;
    if (op.kind === 'clean') {
      if (typeof op.key !== 'string' || !snapshot.corrupt.some(c => c.key === op.key)) return {kind:'blocked',message:'破損状態が変化しました。再確認してください。'};
      key = op.key; expected = null;
      const observed = snapshot.corrupt.find(c=>c.key===key);
      observedValue = Object.hasOwn(op,'observedValue') ? op.observedValue : observed.observedValue;
      if (observed.observedValue !== observedValue) return {kind:'blocked',message:'破損状態が変化しました。再確認してください。'};
    } else {
      if (!isId(op.id) || !['add','remove'].includes(op.kind)) return {kind:'blocked',message:'対象が不正です。'};
      key = keyFor(op.id); expected = op.kind === 'add' ? '1' : null;
      if (snapshot.corrupt.some(c => c.key === key)) return {kind:'blocked',message:'破損設定を明示的に整理してから操作してください。'};
      if (op.kind === 'add' && !catalog.sources.some(s => s.sourceId === op.id && s.selectable)) return {kind:'blocked',message:'現在この情報源は新規購読できません。'};
    }
    let storage, before;
    try { storage = getStorage(); before = storage.getItem(key); }
    catch (_) { return {kind:'blocked',message:'設定を読み取れないため変更しませんでした。'}; }
    // Do not remove a changed value using a previous cleanup observation.
    if (op.kind === 'clean' && (before !== observedValue || (isId(key.slice(KEY_PREFIX.length)) && before === '1'))) return {kind:'blocked',message:'破損状態が変化しました。再確認してください。'};
    if (op.kind !== 'clean' && before !== null && before !== '1') return {kind:'blocked',message:'対象の設定が破損しています。変更しませんでした。'};
    try {
      if (before !== expected) {
        if (expected === null) storage.removeItem(key); else storage.setItem(key,expected);
      }
    } catch (_) { return {kind:'failed',message:'保存・削除処理に失敗しました。実値を再確認します。'}; }
    try {
      if (storage.getItem(key) !== expected) return {kind:'uncertain',message:'読戻し値が一致しません。自動再送しません。'};
    } catch (_) { return {kind:'uncertain',message:'変更結果を読み戻せません。自動再送しません。'}; }
    return {kind:'confirmed',key,expected,message:'対象キーの読戻しを確認しました（この時点の結果）。'};
  }
  function safeOriginal(item,origin,allowlist) {
    if (item.linkOpenMode !== 'SAME_TAB' || typeof item.originalUrl !== 'string') return null;
    try {
      const url = new URL(item.originalUrl);
      const rule = allowlist.find(r => r.articleId === item.articleId && r.sourceId === item.sourceId &&
        typeof r.path === 'string' && /^\/originals\/[A-Za-z0-9_-]+\.html$/.test(r.path) && url.pathname === r.path);
      if (!rule || url.origin !== origin || url.protocol !== 'http:' || url.username || url.password || url.search || url.hash || item.originalUrl !== origin + rule.path) return null;
      return origin + rule.path;
    } catch (_) { return null; }
  }
  NS.core = Object.freeze({PREFIX,KEY_PREFIX,MAX_IDS,MAX_PAGE,MAX_PAGE_SIZE,ApiError,isId,validPage,keyFor,
    validateCatalog,makeQuery,validateArticles,readSubscriptions,sameSubscriptions,reconcile,mutateSubscription,safeOriginal});
})(globalThis);
