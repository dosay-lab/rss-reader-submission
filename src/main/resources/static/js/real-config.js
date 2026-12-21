/* Intentionally disabled. Verify permission + original files/HTTP first.
 * The only concrete original URL recorded in STATUS v0.92 is ID 1 / A.
 * Never infer other real original paths from IDs. See README and handoff.
 */
window.RSS07.realConfig=Object.freeze({
  enabled:false,
  origin:'http://127.0.0.1:18085',
  approvedOriginals:Object.freeze([
    Object.freeze({articleId:'1',sourceId:'A',path:'/originals/A-001.html'})
  ])
});
