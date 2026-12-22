import { chromium } from 'playwright';
import { spawn, execFileSync } from 'node:child_process';
import { mkdtempSync, mkdirSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import { once } from 'node:events';
import { setTimeout as sleep } from 'node:timers/promises';
const root=resolve(import.meta.dirname,'..'), out=join(root,'target','browser-evidence');
mkdirSync(out,{recursive:true});
const cwd=mkdtempSync(join(tmpdir(),'rss-d070-ui-')),jar=join(root,'app','rss-reader.jar');
const results=[];let p=null,browserInstance=null;
function ok(x,name){if(!x)throw Error('BROWSER_FAIL '+name);results.push(name);console.log('BROWSER_PASS '+name);}
function java(action){execFileSync('java',['-jar',jar,'--submission.action='+action],{cwd,timeout:120000});}
async function start(){
 const proc=spawn('script',['-q','-e','-c','java -jar '+jar+' --submission.action=view','/dev/null'],{cwd,stdio:['pipe','pipe','pipe']});
 let logs='';proc.stdout.on('data',x=>logs+=x.toString());proc.stderr.on('data',x=>logs+=x.toString());
 for(let i=0;i<130;i++){
  if(proc.exitCode!==null)throw Error('SERVER_EXIT '+logs.slice(-1000));
  try{const r=await fetch('http://127.0.0.1:18085/',{signal:AbortSignal.timeout(1000)});if(r.ok)return proc;}catch{}
  await sleep(200);
 }
 throw Error('SERVER_TIMEOUT '+logs.slice(-1000));
}
async function stop(proc){
 if(!proc||proc.exitCode!==null)return;
 proc.stdin.write('STOP\n');await Promise.race([once(proc,'exit'),sleep(20000).then(()=>{throw Error('STOP_TIMEOUT');})]);
 ok(proc.exitCode===0,'Graceful stop exit0');
}
function link(page,h){return page.locator('a[href="#'+h+'"]').first();}
async function screen(page,title){await page.waitForFunction(t=>document.getElementById('screen-title')?.textContent===t,title,{timeout:10000});}
try{
 java('init');java('import-self');java('check');
 p=await start();browserInstance=await chromium.launch({headless:true});
 const context=await browserInstance.newContext({viewport:{width:1280,height:800}});
 const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(String(e)));
 await page.goto('http://127.0.0.1:18085/');await screen(page,'購読記事');
 ok((await page.locator('#counts').innerText()).includes('自作RSS 108件'),'Self 108 shown');
 await link(page,'sources').click();await screen(page,'情報源を選ぶ');
 const choice=page.locator('label.choice').filter({hasText:'自作RSS｜まちと暮らし'}).locator('input[type=checkbox]');
 await choice.check();
 const stored=()=>page.evaluate(()=>JSON.parse(localStorage.getItem('rss-reader:submission-v06:settings')));
 ok((await stored()).sources.includes('SELF-01'),'Subscribe persisted');
 await link(page,'articles').click();await screen(page,'購読記事');
 ok((await page.locator('li.card').count())===12,'Subscribed list paginated');
 await page.reload();await screen(page,'購読記事');
 ok((await page.locator('li.card').count())===12,'Reload retains subscription');
 await link(page,'interests').click();await screen(page,'興味ジャンルを選ぶ');
 await page.locator('label.choice').filter({hasText:'デジタル行政'}).locator('input[type=checkbox]').check();
 ok((await stored()).interests.includes('digital-government'),'Interest saved');
 await link(page,'genres').click();await screen(page,'本棚を眺める');
 await link(page,'explore/architecture').first().click();await screen(page,'建築の棚');
 ok((await page.locator('section.shelf').count())===2,'Two separate shelves');
 const snapshot=JSON.stringify(await stored());
 await link(page,'explore/urban').first().click();await screen(page,'都市計画の棚');
 ok(JSON.stringify(await stored())===snapshot,'Explore does not change settings');
 await page.screenshot({path:join(out,'desktop.png'),fullPage:true});
 await page.setViewportSize({width:360,height:800});await page.reload();await screen(page,'都市計画の棚');
 let width=await page.evaluate(()=>[document.documentElement.scrollWidth,innerWidth]);
 ok(width[0]<=width[1]+2,'Mobile 360 no horizontal overflow');
 await page.screenshot({path:join(out,'mobile.png'),fullPage:true});
 await page.evaluate(()=>document.documentElement.style.fontSize='200%');
 width=await page.evaluate(()=>[document.documentElement.scrollWidth,innerWidth]);
 ok(width[0]<=width[1]+2,'200 percent root-font simulation no overflow');
 await page.screenshot({path:join(out,'mobile-font200.png'),fullPage:true});
 await page.keyboard.press('Tab');
 ok(await page.evaluate(()=>document.activeElement!==document.body),'Tab focuses element');
 await link(page,'sources').click();await screen(page,'情報源を選ぶ');await choice.uncheck();
 ok(!(await stored()).sources.includes('SELF-01'),'Unsubscribe saved');
 await stop(p);p=null;p=await start();
 await page.reload();await screen(page,'情報源を選ぶ');
 ok((await stored()).interests.includes('digital-government')&&!(await stored()).sources.includes('SELF-01'),'Settings persist after server restart');
 await page.evaluate(()=>localStorage.setItem('rss-reader:submission-v06:settings','{"version":100,"sources":["SELF-01"]}'));
 await page.reload();await screen(page,'情報源を選ぶ');
 ok((await page.locator('#notice').innerText()).includes('設定を読み取れません'),'Malformed settings detected');
 ok((await page.evaluate(()=>localStorage.getItem('rss-reader:submission-v06:settings'))).includes('"version":100'),'Malformed settings not silently erased');
 ok(errors.length===0,'No page JS errors');
 writeFileSync(join(out,'results.json'),JSON.stringify({tests:results,scope:'self-authored offline; simulated font size, not browser zoom'},null,2));
 console.log('D070_BROWSER '+results.length+'/'+results.length+' PASS');
}catch(e){
 console.error(e);writeFileSync(join(out,'failure.json'),JSON.stringify({tests:results,error:String(e)},null,2));throw e;
}finally{if(browserInstance)await browserInstance.close();if(p)await stop(p);}
