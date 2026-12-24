const {test,expect} = require('@playwright/test');
const nav = (page,name) => page.getByRole('navigation',{name:'Main navigation'}).getByRole('button',{name,exact:true});
async function open(page){await page.goto('/');await expect(nav(page,'Start here')).toBeVisible();}
// The two tasks and two VMs that most tests use, instead of the example workload.
const smallTasks='id,cpuCores,ramMb,storageMb,bandwidthMbps,lengthMI,arrivalSeconds\nt0,0.3,2048,500,10,5000,0\nt1,0.8,8192,500,20,12000,0\n';
const smallVms='id,mips,cpuCores,ramMb,storageMb,bandwidthMbps\nvm0,2000,2,32768,1000000,10000\nvm1,4000,2,4096,1000000,10000\n';
const csv=(name,text)=>({name,mimeType:'text/csv',buffer:Buffer.from(text)});
async function openSmall(page){
 await open(page);await nav(page,'Workload').click();const files=page.locator('input[type=file]');
 await files.first().setInputFiles(csv('tasks.csv',smallTasks));await expect(page.getByText('2 tasks · 10 VMs')).toBeVisible();
 await files.nth(1).setInputFiles(csv('vms.csv',smallVms));await expect(page.getByText('2 tasks · 2 VMs')).toBeVisible();
}
const compare=async(page,kind)=>{await nav(page,'Compare algorithms').click();await page.getByRole('group',{name:'Kind of comparison'}).getByRole('button',{name:kind}).click();};
async function builder(page){await nav(page,'Run an experiment').click();await expect(page.getByRole('heading',{name:'Run an experiment'})).toBeVisible();}
async function run(page){await builder(page);await page.getByRole('button',{name:'Run',exact:true}).click();await expect(page.getByRole('heading',{name:'What each VM does over time'})).toBeVisible({timeout:90000});}

test('01 start page and backend connectivity',async({page,request})=>{
 await open(page);await expect(page.getByRole('heading',{name:'What do you want to do?'})).toBeVisible();await expect(page.getByText('Backend connected')).toBeVisible();
 const r=await request.get('/api/v1/health');expect(r.ok()).toBeTruthy();expect((await r.json()).status).toBe('UP');
});
test('02 all twelve navigation destinations',async({page})=>{
 await open(page);await expect(page.getByRole('navigation',{name:'Main navigation'}).getByRole('button')).toHaveCount(12);
 for(const label of ['Teaching mode','Workload','Trace import','Your algorithm','Run an experiment','Compare algorithms','Sensitivity view','Weight sliders','Latest result','Saved runs','Repeat an experiment']){
  await nav(page,label).click();await expect(page.getByRole('heading',{level:1,name:label,exact:true})).toBeVisible();
 }
 await nav(page,'Start here').click();await expect(page.getByRole('heading',{name:'What do you want to do?'})).toBeVisible();
});
test('03 algorithm selection and editable inputs',async({page})=>{
 await open(page);await builder(page);
 for(const a of ['Fixed GA','Fitness-adaptive GA','SHADE']){await page.getByRole('button',{name:new RegExp('^'+a)}).click();await expect(page.locator('.run-detail').filter({hasText:'Algorithm'})).toContainText(a);}
 await page.getByLabel('Random seed').fill('934');await expect(page.locator('.run-detail').filter({hasText:'Seed'})).toContainText('934');
});
test('04 add and remove task and VM',async({page})=>{
 await openSmall(page);await builder(page);
 await page.getByRole('button',{name:'Add task'}).click();await expect(page.getByLabel('task 2 ID')).toBeVisible();
 await page.getByRole('button',{name:/Remove task/}).last().click();await expect(page.getByLabel('task 2 ID')).toHaveCount(0);
 await page.getByRole('button',{name:'Add VM'}).click();await expect(page.getByLabel('VM 2 ID')).toBeVisible();
 await page.getByRole('button',{name:/Remove VM/}).last().click();await expect(page.getByLabel('VM 2 ID')).toHaveCount(0);
});
test('05 invalid weights prevent submission',async({page})=>{
 await open(page);await builder(page);await page.locator('#weight-cpu').fill('0.8');
 await expect(page.getByText('The weights add up to 1.4. They must be 1.')).toBeVisible();await expect(page.getByRole('button',{name:'Run',exact:true})).toBeDisabled();
});
test('06 invalid advanced JSON reports error',async({page})=>{
 await open(page);await builder(page);await page.getByRole('button',{name:/Edit everything as text/}).click();
 await page.getByLabel('Experiment JSON').fill('{not-json');await page.getByRole('button',{name:'Apply',exact:true}).click();
 await expect(page.getByRole('alert')).toBeVisible();
});
test('07 a run and its result page',async({page})=>{
 await open(page);await run(page);
 await expect(page.getByRole('heading',{name:'Latest result'})).toBeVisible();await expect(page.getByText('SHADE placed 50 tasks on 10 VMs without breaking any capacity limit.')).toBeVisible();
 const timeline=page.getByRole('figure',{name:'What each VM does over time'});await expect(timeline.getByRole('img')).toHaveCount(10);await expect(timeline.locator('.vm-track i')).toHaveCount(50);
 const rows=await page.getByRole('table',{name:'Every task'}).locator('tbody tr').evaluateAll(all=>all.map(r=>[...r.cells].map(c=>c.textContent)));expect(rows).toHaveLength(50);
 // The number of bars per VM and the last finish agree with the table.
 for(const track of await timeline.getByRole('img').all()){const vm=(await track.getAttribute('aria-label')).split(':')[0];await expect(track.locator('i')).toHaveCount(rows.filter(r=>r[1]===vm).length);}
 const last=Math.max(...rows.map(r=>parseFloat(r[4].replace(',',''))));await expect(page.locator('.metric').filter({hasText:'Last task finishes'})).toContainText(`${last} s`);
 await timeline.locator('.vm-track i').first().hover();const [name]=(await page.locator('.vm-tip b').allTextContents());const row=rows.find(r=>r[0]===name);await expect(page.locator('.vm-tip')).toContainText(`${row[3]} to ${row[4]}`);
 await expect(page.getByText('How much of the VMs was used')).toBeVisible();await expect(page.getByRole('table',{name:'Balance'}).locator('tr')).toHaveCount(5);
 const download=page.waitForEvent('download');await page.getByRole('button',{name:/Export all data/}).click();expect((await download).suggestedFilename()).toMatch(/^saco-job-/);
});
test('08 seven charts and SVG export',async({page})=>{
 await open(page);await run(page);await page.getByText('More charts to look at or download').click();
 for(const title of ['Gantt chart','Tasks of each VM','Use of the four resources','Events','Algorithm comparison','Fitness convergence','How SACO is built'])await expect(page.getByRole('heading',{name:title,exact:true})).toBeVisible();
 for(const id of ['gantt','assignment','utilization','events'])await expect(page.locator('#saco-'+id)).toBeVisible();
 const download=page.waitForEvent('download');await page.locator('.sv-panel').filter({has:page.getByRole('heading',{name:'Gantt chart'})}).getByRole('button',{name:'Export SVG'}).click();expect((await download).suggestedFilename()).toMatch(/\.svg$/);
 await nav(page,'Workload').click();await expect(page.getByText('More charts to look at or download')).toHaveCount(0);
});
test('09 chart filters',async({page})=>{
 await open(page);await run(page);await page.getByText('More charts to look at or download').click();
 await page.getByRole('group',{name:'Visualization filter'}).getByRole('button',{name:'How it is built'}).click();
 await expect(page.getByRole('heading',{name:'How SACO is built'})).toBeVisible();
 await expect(page.getByRole('heading',{name:'Gantt chart'})).toHaveCount(0);
});
test('10 experiment history persists after reload',async({page})=>{
 await open(page);await run(page);
  await expect.poll(async () => page.evaluate(async () => {
    return new Promise((resolve, reject) => {
      const request = indexedDB.open('saco-research-studio', 1);
      request.onerror = () => reject(request.error);
      request.onsuccess = () => {
        const db = request.result;
        const tx = db.transaction('experiments', 'readonly');
        const count = tx.objectStore('experiments').count();
        count.onsuccess = () => resolve(count.result);
        count.onerror = () => reject(count.error);
        tx.oncomplete = () => db.close();
      };
    });
  }), {timeout: 15000}).toBeGreaterThan(0);
  await page.reload();await nav(page,'Saved runs').click();
 await expect(page.getByRole('heading',{name:'Saved runs'})).toBeVisible();
 await expect(page.locator('table tbody tr').first()).toBeVisible({timeout:15000});
});
test('11 workload manager CSV import and validation',async({page})=>{
 await open(page);await nav(page,'Workload').click();
 await expect(page.getByText('No problems found. Every task fits on at least one VM.')).toBeVisible();
 await page.locator('input[type=file]').first().setInputFiles(csv('tasks.csv','id,cpuCores,ramMb,storageMb,bandwidthMbps,lengthMI,arrivalSeconds\nt100,0.5,1024,100,10,1000,0\n'));
 await expect(page.getByText('1 tasks · 10 VMs')).toBeVisible();
});
test('12 invalid CSV shows validation error',async({page})=>{
 await open(page);await nav(page,'Workload').click();
 await page.locator('input[type=file]').first().setInputFiles({name:'invalid.csv',mimeType:'text/csv',buffer:Buffer.from('id,cpuCores\nt1,1\n')});
 await expect(page.getByText(/Missing columns|validation issue|CSV/i).last()).toBeVisible();
});
test('13 browser-local dataset save survives reload',async({page})=>{
 await open(page);await nav(page,'Workload').click();
 await page.getByLabel('Dataset name').fill('E2E dataset');
 await page.getByRole('button',{name:/Save dataset/i}).click();
 await expect(page.getByText('E2E dataset').first()).toBeVisible();await page.reload();await nav(page,'Workload').click();await expect(page.getByText('E2E dataset').first()).toBeVisible();
});
test('14 one-seed three-algorithm batch and persistence',async({page})=>{
 await open(page);await compare(page,'Many seeds');
 await page.getByLabel('First seed').fill('12345');await page.getByLabel(/Number of seeds/).fill('1');
 await page.getByRole('button',{name:'Start the runs'}).click();
 await expect(page.getByText(/^3 runs/)).toBeVisible();
 await expect(page.getByText('Finished').last()).toBeVisible({timeout:120000});
 await expect.poll(async () => page.evaluate(async () => {
    return new Promise((resolve, reject) => {
      const request = indexedDB.open('saco-research-studio', 1);
      request.onerror = () => reject(request.error);
      request.onsuccess = () => {
        const db = request.result;
        const tx = db.transaction('batches', 'readonly');
        const count = tx.objectStore('batches').count();
        count.onsuccess = () => resolve(count.result);
        count.onerror = () => reject(count.error);
        tx.oncomplete = () => db.close();
      };
    });
  }), {timeout: 15000}).toBeGreaterThan(0);
 await expect(page.getByRole('table').first().locator('tbody tr')).toHaveCount(3);
  await page.reload();await compare(page,'Many seeds');await expect(page.locator('table tbody tr').first()).toBeVisible({timeout:15000});
});
test('15 frontend API failure gives user feedback',async({page})=>{
 await page.route('**/api/v1/optimize',route=>route.fulfill({status:503,contentType:'application/json',body:JSON.stringify({message:'E2E simulated outage'})}));
 await open(page);await builder(page);await page.getByRole('button',{name:'Run',exact:true}).click();
 await expect(page.getByRole('alert')).toContainText('E2E simulated outage',{timeout:15000});
});
test('16 mobile viewport has usable navigation and no document overflow',async({page})=>{
 await page.setViewportSize({width:390,height:844});await open(page);
 await expect(nav(page,'Run an experiment')).toBeVisible();await nav(page,'Run an experiment').click();
 await expect(page.getByRole('heading',{name:'Run an experiment'})).toBeVisible();
 for(const label of ['Start here','Compare algorithms','Latest result'])await nav(page,label).click();
 const width=await page.evaluate(()=>({scroll:document.documentElement.scrollWidth,viewport:innerWidth}));
 expect(width.scroll).toBeLessThanOrEqual(width.viewport+2);
});
test('17 keyboard navigation and semantic landmarks',async({page})=>{
 await open(page);await expect(page.getByRole('navigation',{name:'Main navigation'})).toBeVisible();
 await page.keyboard.press('Tab');const focused=await page.evaluate(()=>document.activeElement?.tagName);
 expect(['A','BUTTON','INPUT']).toContain(focused);
});
test('18 no uncaught browser exceptions during navigation',async({page})=>{
 const errors=[];page.on('pageerror',error=>errors.push(error.message));
 await open(page);for(const label of ['Run an experiment','Workload','Compare algorithms','Saved runs','Start here'])await nav(page,label).click();
 expect(errors).toEqual([]);
});
test('19 fair comparison tunes, tests and reports a verdict',async({page})=>{
 await open(page);await compare(page,'Fair comparison');
 await expect(page.getByText('50 tasks · 10 VMs')).toBeVisible();
 await page.getByLabel(/Tuning seeds/).fill('2');await page.getByLabel(/Test seeds/).fill('6');
 await expect(page.getByText('54 runs')).toBeVisible();
 await page.getByRole('checkbox',{name:/Balance load by VM size/}).check();
 await page.getByRole('button',{name:'Start fair comparison'}).click();
 await expect(page.getByRole('heading',{name:'Result'})).toBeVisible({timeout:80000});
 await expect(page.getByText('Load balanced by VM size.')).toBeVisible();
 const results=page.getByRole('table',{name:'Test results'});
 for(const name of ['SHADE','Fixed GA','Fitness-adaptive GA','Round-Robin','Min-Min'])await expect(results.getByRole('cell',{name,exact:true})).toBeVisible();
 await expect(page.getByRole('table',{name:'Significance tests'}).locator('tbody tr')).toHaveCount(3);
 await page.getByText('Tuning details').click();await expect(page.getByRole('table',{name:'Tuning'}).locator('tbody tr')).toHaveCount(18);
 const download=page.waitForEvent('download');await page.getByRole('button',{name:'Export CSV'}).click();expect((await download).suggestedFilename()).toBe('saco-fair-comparison.csv');
 await page.reload();await compare(page,'Fair comparison');await expect(page.getByRole('heading',{name:'Result'})).toBeVisible();
});
test('20 fair comparison can be stopped',async({page})=>{
 await open(page);await compare(page,'Fair comparison');
 await page.getByLabel(/Tuning seeds/).fill('30');await page.getByLabel(/Test seeds/).fill('60');
 await page.getByRole('button',{name:'Start fair comparison'}).click();
 await page.getByRole('button',{name:'Stop'}).click();
 await expect(page.getByText('The comparison was stopped.')).toBeVisible({timeout:15000});
 await expect(page.getByRole('button',{name:'Start fair comparison'})).toBeEnabled();
});
const writeScript=async(page,script)=>{
 await openSmall(page);await nav(page,'Your algorithm').click();
 await page.getByLabel('Algorithm script').fill(script);await page.getByRole('button',{name:'Check script'}).click();
};
test('21 own algorithm: every example is checked and scored',async({page})=>{
 await open(page);await nav(page,'Your algorithm').click();
 for(const [label,name] of [['Longest task first (simple rule)','Longest task first'],['Hill climbing (with settings)','Hill climbing'],['Random search (as a class)','Random search']]){
  await page.getByLabel('Start from an example').selectOption(label);
  await expect(page.getByRole('button',{name:'Compare it'})).toBeDisabled();
  await page.getByRole('button',{name:'Check script'}).click();
  await expect(page.getByText(name+' works.')).toBeVisible();
 }
});
test('22 own algorithm is uploaded and compared with the others',async({page})=>{
 await open(page);await compare(page,'Fair comparison');
 await nav(page,'Your algorithm').click();
 const script="const name='Uploaded';const settings=[{label:'two',n:2},{label:'fifty',n:50}];function schedule(p,tools,s){let best,f=Infinity;for(let i=0;i<s.n;i++){const x=tools.allowedVms.map(v=>v[tools.randomInt(v.length)]);const y=tools.evaluate(x);if(y<f){f=y;best=x;}}return best;}";
 await page.locator('input[type=file]').setInputFiles({name:'mine.js',mimeType:'text/javascript',buffer:Buffer.from(script)});
 await page.getByRole('button',{name:'Check script'}).click();await expect(page.getByText('Uploaded works.')).toBeVisible();
 await compare(page,'Fair comparison');
 await page.getByLabel(/Tuning seeds/).fill('2');await page.getByLabel(/Test seeds/).fill('6');
 await page.getByRole('checkbox',{name:/Balance load by VM size/}).check();
 await expect(page.getByRole('checkbox',{name:'Include your algorithm: Uploaded'})).toBeChecked();
 await page.getByRole('button',{name:'Start fair comparison'}).click();
 await expect(page.getByRole('heading',{name:'Result'})).toBeVisible({timeout:80000});
 const row=page.getByRole('table',{name:'Test results'}).getByRole('row').filter({hasText:'Uploaded'});
 await expect(row).toContainText('fifty');
 await expect(page.getByRole('table',{name:'Significance tests'}).locator('tbody tr')).toHaveCount(6);
 await expect(page.getByText('Uploaded used 50 of 10000 evaluations')).toBeVisible();
});
test('23 own algorithm: mistakes are explained',async({page})=>{
 for(const [script,message] of [
  ['const x = ;','Unexpected token'],
  ['const a = 1;','needs a function called schedule'],
  ['function schedule(p){return [0];}','one VM number for each of the 2 tasks'],
  ['function schedule(p){return [0,7];}','was given VM number 7'],
  ['function schedule(p){return [0,1];}','Task t1 does not fit VM vm1']]){
  await writeScript(page,script);await expect(page.getByRole('alert')).toContainText(message);
  await expect(page.getByRole('button',{name:'Compare it'})).toBeDisabled();
 }
});
test('24 own algorithm cannot reach the network or saved data',async({page})=>{
 const answers=[];page.on('response',r=>{if(r.url().includes('/api/v1/environment'))answers.push(r.url());});
 const seen=probe=>`function schedule(){let r;try{r=${probe};}catch(e){r='blocked '+e.name;}throw new Error('probe: '+r);}`;
 for(const probe of ["typeof localStorage","typeof document","typeof window"]){
  await writeScript(page,seen(probe));await expect(page.getByRole('alert')).toContainText('probe: undefined');
 }
 await writeScript(page,seen("(()=>{const x=new XMLHttpRequest();x.open('GET','"+new URL(page.url()).origin+"/api/v1/environment',false);x.send();return x.status+x.responseText;})()"));
 await expect(page.getByRole('alert')).toContainText('probe: blocked');
 await writeScript(page,seen("indexedDB.open('x')&&'open'"));await expect(page.getByRole('alert')).toContainText('probe: blocked');
 expect(answers).toEqual([]);
});
test('25 own algorithm: an endless loop can be stopped',async({page})=>{
 await writeScript(page,"const name='Slow';function schedule(p,tools){if(tools.evaluationsLeft()<10000)while(true){}return [0,0];}");
 await expect(page.getByText('Slow works.')).toBeVisible();
 await page.evaluate(()=>localStorage.setItem('saco.your-algorithm.v1',JSON.stringify({name:'Slow',script:'function schedule(){while(true){}}'})));
 await page.getByRole('button',{name:'Compare it'}).click();
 await expect(page.getByText(/Slow: 0 of/)).toBeVisible();
 await page.getByRole('button',{name:'Stop',exact:true}).click();
 await expect(page.getByRole('alert')).toContainText('The script was stopped.');
 await expect(page.getByRole('button',{name:'Start fair comparison'})).toBeEnabled();
});
test('26 Compare it starts the comparison and shows the result',async({page})=>{
 await open(page);await compare(page,'Fair comparison');
 await nav(page,'Your algorithm').click();await page.getByRole('button',{name:'Check script'}).click();
 await page.getByRole('button',{name:'Compare it'}).click();
 await expect(page.getByRole('heading',{name:'Fair comparison'})).toBeVisible();
 await expect(page.getByRole('heading',{name:'Result'})).toBeInViewport({timeout:80000});
 await expect(page.getByRole('table',{name:'Test results'}).getByRole('cell',{name:'Longest task first',exact:true})).toBeVisible();
 await nav(page,'Your algorithm').click();await compare(page,'Fair comparison');
 await expect(page.getByRole('button',{name:'Start fair comparison'})).toBeEnabled();await expect(page.getByRole('heading',{name:'Result'})).toBeVisible();
});

// Made-up rows in the layout of each public trace.
const zlib=require('zlib');
const alibabaRows='bad,row\n'+Array.from({length:12},(_,i)=>['M'+i,i===4?2:1,'j_'+i,1,i===2?'Failed':'Terminated',1000+i,1000+i+(i===5?0:60*(i+1)),[50,100,200,30,400,100][i%6],0.1+i/10].join(',')+'\n').join('');
const googleRow=(time,job,event,cpu,ram,disk)=>[time*1e6,'',job,0,'',event,'user',1,0,cpu,ram,disk,0].join(',')+'\n';
function tar(name,text){
 const header=Buffer.alloc(512);header.write(name,0);header.write(Buffer.byteLength(text).toString(8).padStart(11,'0'),124);header.write('ustar',257);
 return Buffer.concat([header,Buffer.from(text),Buffer.alloc(1024+(512-Buffer.byteLength(text)%512)%512)]);
}
function zip(name,data){
 const packed=zlib.deflateRawSync(data),n=Buffer.from(name),local=Buffer.alloc(30),entry=Buffer.alloc(46),end=Buffer.alloc(22);
 local.writeUInt32LE(0x04034b50,0);local.writeUInt16LE(8,8);local.writeUInt16LE(n.length,26);
 entry.writeUInt32LE(0x02014b50,0);entry.writeUInt16LE(8,10);entry.writeUInt32LE(packed.length,20);entry.writeUInt32LE(data.length,24);entry.writeUInt16LE(n.length,28);
 end.writeUInt32LE(0x06054b50,0);end.writeUInt16LE(1,8);end.writeUInt16LE(1,10);end.writeUInt32LE(46+n.length,12);end.writeUInt32LE(30+n.length+packed.length,16);
 return Buffer.concat([local,n,packed,entry,n,end]);
}
async function chooseTrace(page,files,name){
 await page.locator('input[type=file]').setInputFiles(files.map(([file,buffer])=>({name:file,mimeType:'application/octet-stream',buffer:Buffer.from(buffer)})));
 if(name)await expect(page.getByText('recognised as '+name)).toBeVisible();
}
async function importedTasks(page){
 await page.getByRole('button',{name:'Import trace'}).click();await expect(page.getByText('The import worked.')).toBeVisible();
 const waiting=page.waitForEvent('download');await page.getByRole('button',{name:'Download tasks (CSV)'}).click();
 const lines=require('fs').readFileSync(await (await waiting).path(),'utf8').trim().split('\n').slice(1);
 return lines.map(l=>l.split(',').slice(1,6).map(Number));
}
function expectClose(actual,expected){
 expect(actual.length).toBe(expected.length);
 actual.flat().forEach((value,i)=>expect(Math.abs(value/expected.flat()[i]-1)).toBeLessThan(1e-12));
}

test('27 Alibaba trace gives the same tasks as SAMOGA',async({page})=>{
 // From AlibabaTraceParser (sample seed 7) and ResourceDemandModel (seed 11) on the same rows.
 const expected=[[.5,917.504,8031.421209762029,182.1899616921143,210000],[1,1572.864,2166.7965613313095,45.35532356437509,720000],[1,1048.576,1680.7824615754978,368.2854005821407,480000],[4,1441.792,268.2097087357458,175.68454387340603,2640000]];
 await open(page);await nav(page,'Trace import').click();
 for(const file of [['batch_task.csv',alibabaRows],['batch_task.csv.gz',zlib.gzipSync(alibabaRows)],['batch_task.tar.gz',zlib.gzipSync(tar('batch_task.csv',alibabaRows))]]){
  await chooseTrace(page,[file],'Alibaba 2018');
  await page.getByLabel(/Number of tasks/).fill('4');await page.getByLabel('Sample seed').fill('7');await page.getByLabel(/generated values/).fill('11');
  expectClose(await importedTasks(page),expected);
 }
 const table=page.getByRole('table',{name:'Resources of the imported tasks'});
 await expect(table.getByRole('row').filter({hasText:'RAM'})).toContainText('from trace');
 await expect(table.getByRole('row').filter({hasText:'Storage'})).toContainText('generated');
});
test('28 Google trace joins the start and end of a task across files',async({page})=>{
 const first=googleRow(0,1,1,.5,.5,.5)+googleRow(10,2,1,.25,.5,.001)+googleRow(20,3,1,.5,.25,.002)+googleRow(30,4,1,.5,.5,.5)+googleRow(40,3,2,.5,.25,.002);
 const second=googleRow(50,1,4,.5,.5,.5)+googleRow(110,2,4,.25,.5,.001)+googleRow(120,3,4,.5,.25,.002)+googleRow(7230,4,4,.5,.5,.5);
 await open(page);await nav(page,'Trace import').click();
 await chooseTrace(page,[['part-00001-of-00500.csv.gz',zlib.gzipSync(second)],['part-00000-of-00500.csv.gz',zlib.gzipSync(first)]],'Google 2011');
 await page.getByLabel(/Longest task in hours/).fill('1');
 // Only job 2 counts: 1 began before the trace, 3 was evicted, 4 is too long. Bandwidth is generated for row 7.
 expectClose(await importedTasks(page),[[1,4096,102.4,77.24829145841842,100000]]);
 await expect(page.getByText('fewer than you asked for')).toBeVisible();
 await expect(page.getByText('1 row left out: longer than your limit.')).toBeVisible();
});
test('29 Azure trace has all four resources from the trace',async({page})=>{
 const sql=await require('../../../saco_full_build_repaired/frontend/node_modules/sql.js')();const db=new sql.Database();
 db.run(`CREATE TABLE vm (vmId INTEGER PRIMARY KEY, tenantId INTEGER, vmTypeId INTEGER, priority INTEGER, starttime REAL, endtime REAL) WITHOUT ROWID;
  CREATE TABLE vmType (id INTEGER PRIMARY KEY, vmTypeId INTEGER, machineId INTEGER, core DOUBLE, memory DOUBLE, hdd DOUBLE, ssd DOUBLE, nic DOUBLE);
  INSERT INTO vmType VALUES (1,1,5,.25,.5,NULL,.125,.1),(2,1,6,.9,.9,NULL,.9,.9),(3,2,5,.5,.5,NULL,.5,.5);
  INSERT INTO vm VALUES (1,1,1,0,1.0,1.5),(2,1,1,0,-1.0,1.0),(3,1,1,0,2.0,NULL),(4,1,2,0,1.0,3.0),(5,1,3,0,1.0,1.1)`);
 await open(page);await nav(page,'Trace import').click();
 await chooseTrace(page,[['trace.zip',zip('packing_trace_zone_a_v1.sqlite',Buffer.from(db.export()))]],'Azure 2020 (packing trace)');
 await expect(page.getByLabel(/Longest task in hours/)).toHaveValue('24');
 expectClose(await importedTasks(page),[[1,4096,12800,200,43200000]]);
 await expect(page.getByRole('table',{name:'Resources of the imported tasks'}).getByText('from trace',{exact:true})).toHaveCount(5);
});
test('30 trace import explains wrong files and settings',async({page})=>{
 await open(page);await nav(page,'Trace import').click();const alert=page.getByRole('alert');
 await chooseTrace(page,[['notes.csv','a,b\n1,2\n']]);await expect(alert).toContainText('notes.csv is not one of the supported trace files');
 await chooseTrace(page,[['a.zip',zip('readme.txt',Buffer.from('x'))]]);await expect(alert).toContainText('There is no .csv or .sqlite file in this zip');
 await chooseTrace(page,[['a.csv',alibabaRows],['b.csv',googleRow(10,2,1,.25,.5,.001)]]);await expect(alert).toContainText('different traces');
 await expect(page.getByRole('button',{name:'Import trace'})).toBeDisabled();
 await chooseTrace(page,[['batch_task.csv',alibabaRows]],'Alibaba 2018');await expect(alert).toHaveCount(0);
 await page.getByLabel(/Number of tasks/).fill('1001');await page.getByRole('button',{name:'Import trace'}).click();await expect(alert).toContainText('from 1 to 1,000');
 await page.getByLabel(/Number of tasks/).fill('5');await page.getByLabel(/Longest task in hours/).fill('0.001');
 await page.getByRole('button',{name:'Import trace'}).click();await expect(alert).toContainText('No usable task was found');
});
test('31 imported trace is saved, loaded and compared',async({page})=>{
 await open(page);await nav(page,'Trace import').click();
 await chooseTrace(page,[['batch_task.csv',alibabaRows]],'Alibaba 2018');await importedTasks(page);
 await page.getByRole('button',{name:'Save as dataset'}).click();await expect(page.getByText('Saved on the Workload page')).toBeVisible();
 await nav(page,'Workload').click();await expect(page.getByText('9 tasks · 10 VMs')).toBeVisible();
 await expect(page.getByText('Generated with seed 2026: Storage, Bandwidth.')).toBeVisible();
 await nav(page,'Trace import').click();await chooseTrace(page,[['batch_task.csv',alibabaRows]],'Alibaba 2018');await importedTasks(page);
 await page.getByRole('button',{name:'Compare the algorithms on it'}).click();
 await expect(page.getByRole('checkbox',{name:/Balance load by VM size/})).toBeChecked();await expect(page.getByText('population 20')).toBeVisible();
 await expect(page.getByRole('heading',{name:'Result'})).toBeVisible({timeout:80000});
});
test('32 sensitivity view shows how far every algorithm moves',async({page})=>{
 await open(page);await compare(page,'Fair comparison');
 await nav(page,'Sensitivity view').click();await page.getByLabel(/Seeds per setting/).fill('5');
 await expect(page.getByText('90 runs')).toBeVisible();
 await page.getByRole('button',{name:'Show the sensitivity'}).click();
 await expect(page.getByRole('heading',{name:'Result'})).toBeVisible({timeout:80000});
 const rows=page.getByRole('table',{name:'Sensitivity',exact:true}).locator('tbody tr');await expect(rows).toHaveCount(3);
 for(const row of await rows.all()){
  const [,best,worst,move]=await row.locator('td').allInnerTexts();
  expect(Math.abs(parseFloat(worst)-parseFloat(best)-parseFloat(move))).toBeLessThan(0.00016);
 }
 const dots=page.getByRole('figure').getByRole('img');await expect(dots).toHaveCount(18);
 await dots.first().focus();await expect(page.locator('.range-tip')).toContainText('memory 10, mutation spread 0.01');
 const download=page.waitForEvent('download');await page.getByRole('button',{name:'Export CSV'}).click();
 const lines=require('fs').readFileSync(await (await download).path(),'utf8').trim().split('\r\n');expect(lines.length).toBe(91);
 await page.reload();await nav(page,'Sensitivity view').click();await expect(page.getByRole('heading',{name:'Result'})).toBeVisible();
});
test('33 sensitivity to the population size',async({page})=>{
 await openSmall(page);await nav(page,'Sensitivity view').click();
 await page.getByLabel('What to change').selectOption('POPULATION');await page.getByLabel(/Seeds per setting/).fill('5');
 await page.getByRole('button',{name:'Show the sensitivity'}).click();
 await expect(page.getByRole('heading',{name:'Result'})).toBeVisible({timeout:80000});
 await page.getByText('All settings',{exact:true}).click();
 await expect(page.getByRole('table',{name:'All settings'}).locator('tbody tr')).toHaveCount(15);
});
test('34 sensitivity of an own algorithm, stopping and wrong input',async({page})=>{
 await writeScript(page,"const name='Two ways';const settings=[{label:'first',v:0},{label:'random',v:1}];function schedule(p,tools,s){return tools.allowedVms.map(v=>v[s.v?tools.randomInt(v.length):0]);}");
 await expect(page.getByText('Two ways works.')).toBeVisible();
 await nav(page,'Sensitivity view').click();await page.getByLabel(/Seeds per setting/).fill('5');
 await page.getByRole('button',{name:'Show the sensitivity'}).click();
 const table=page.getByRole('table',{name:'Sensitivity',exact:true});
 await expect(table.getByRole('row').filter({hasText:'Two ways'})).toBeVisible({timeout:80000});
 await expect(page.getByText('Two ways has 2 settings and the GAs have 6.')).toBeVisible();
 await writeScript(page,"const name='One way';function schedule(p,tools){return tools.allowedVms.map(v=>v[0]);}");
 await expect(page.getByText('One way works.')).toBeVisible();
 await nav(page,'Sensitivity view').click();await page.getByLabel(/Seeds per setting/).fill('5');
 await page.getByRole('button',{name:'Show the sensitivity'}).click();
 await expect(page.getByText('One way was left out')).toBeVisible();await expect(table.locator('tbody tr')).toHaveCount(3,{timeout:80000});
 await page.getByLabel(/Seeds per setting/).fill('2');await page.getByRole('button',{name:'Show the sensitivity'}).click();
 await expect(page.getByRole('alert')).toContainText('from 5 to 60');
 await page.getByLabel(/Seeds per setting/).fill('60');await page.getByRole('button',{name:'Show the sensitivity'}).click();
 await page.getByRole('button',{name:'Stop',exact:true}).click();await expect(page.getByText('The study was stopped.')).toBeVisible();
});

async function saveFile(page){
 const waiting=page.waitForEvent('download');await page.getByRole('button',{name:'Save experiment file'}).click();
 const file=await waiting;expect(file.suggestedFilename()).toMatch(/^saco-\w+-\d{4}-\d\d-\d\d\.json$/);
 return JSON.parse(require('fs').readFileSync(await file.path(),'utf8'));
}
async function openFile(page,content){
 await nav(page,'Repeat an experiment').click();
 await page.locator('input[type=file]').setInputFiles({name:'experiment.json',mimeType:'application/json',buffer:Buffer.from(typeof content==='string'?content:JSON.stringify(content))});
}
// Repeats the file in a new browser profile, as another person would.
async function repeatElsewhere(browser,page,file){
 const context=await browser.newContext({baseURL:new URL(page.url()).origin});const other=await context.newPage();
 await open(other);await openFile(other,file);await other.getByRole('button',{name:'Run it again'}).click();
 await expect(other.getByRole('heading',{name:'Saved and repeated'})).toBeVisible({timeout:80000});return other;
}
const exact='Repeated exactly. Every number is the same as in the file.';

test('35 a single run is saved and repeated exactly',async({page,browser})=>{
 await open(page);await run(page);const file=await saveFile(page);
 expect(file.type).toBe('single');expect(file.results.numbers).toHaveLength(1);expect(file.environment.algorithms).toMatch(/^[0-9a-f]{12}$/);
 const other=await repeatElsewhere(browser,page,file);await expect(other.getByText(exact)).toBeVisible();
 await other.getByRole('button',{name:'Use its workload and settings'}).click();
 await builder(other);await expect(other.getByLabel('Random seed')).toHaveValue(String(file.request.seed));
});
test('36 a multi-seed experiment and a sensitivity study are repeated exactly',async({page,browser})=>{
 await open(page);await compare(page,'Many seeds');await page.getByLabel(/Number of seeds/).fill('2');
 await page.getByRole('button',{name:'Start the runs'}).click();
 await expect(page.getByRole('button',{name:'Save experiment file'})).toBeVisible({timeout:80000});
 const batch=await saveFile(page);expect(batch.results.numbers).toHaveLength(6);
 await expect((await repeatElsewhere(browser,page,batch)).getByText(exact)).toBeVisible();
 await nav(page,'Sensitivity view').click();await page.getByLabel(/Seeds per setting/).fill('5');
 await page.getByRole('button',{name:'Show the sensitivity'}).click();await expect(page.getByRole('heading',{name:'Result'})).toBeVisible({timeout:80000});
 const study=await saveFile(page);expect(study.results.numbers).toHaveLength(90);
 await expect((await repeatElsewhere(browser,page,study)).getByText(exact)).toBeVisible();
});
test('37 a fair comparison with an own algorithm is repeated exactly',async({page,browser})=>{
 await open(page);await compare(page,'Fair comparison');
 await nav(page,'Your algorithm').click();
 await page.getByLabel('Algorithm script').fill("const name='Lucky';const settings=[{label:'few',n:5},{label:'many',n:40}];function schedule(p,tools,s){let best,f=Infinity;for(let i=0;i<s.n;i++){const x=tools.allowedVms.map(v=>v[tools.randomInt(v.length)]);const y=tools.evaluate(x);if(y<f){f=y;best=x;}}return best;}");
 await page.getByRole('button',{name:'Check script'}).click();await expect(page.getByText('Lucky works.')).toBeVisible();
 await compare(page,'Fair comparison');await page.getByLabel(/Tuning seeds/).fill('2');await page.getByLabel(/Test seeds/).fill('6');
 await page.getByRole('button',{name:'Start fair comparison'}).click();await expect(page.getByRole('heading',{name:'Result'})).toBeVisible({timeout:80000});
 await page.reload();await compare(page,'Fair comparison');
 const file=await saveFile(page);expect(file.algorithm.name).toBe('Lucky');expect(file.results.numbers).toHaveLength(4*6+2+20);
 const other=await repeatElsewhere(browser,page,file);await expect(other.getByText(exact)).toBeVisible();
 await expect(other.getByRole('table',{name:'Saved and repeated'}).getByRole('row').filter({hasText:'Lucky'}).first()).toContainText('6 of 6');
 // A repeated run can be stopped.
 delete file.algorithm;file.request.workload.maxEvaluations=1000000;await openFile(page,file);
 await page.getByRole('button',{name:'Run it again'}).click();await expect(page.getByText(/Tuning: \d+ of/)).toBeVisible();
 await page.getByRole('button',{name:'Stop',exact:true}).click();await expect(page.getByRole('alert')).toContainText('The run was stopped.');
});
test('38 differences and unsuitable files are explained',async({page,browser})=>{
 await open(page);await run(page);const file=await saveFile(page);
 const changed=structuredClone(file);changed.results.numbers[0].fitness+=0.01;
 let other=await repeatElsewhere(browser,page,changed);
 await expect(other.getByText('0 of 1 numbers are the same as in the file.')).toBeVisible();await expect(other.getByText(/largest difference in fitness is 0\.010/)).toBeVisible();
 await expect(other.getByText(/probably changed after it was saved/)).toBeVisible();
 changed.environment.computer='Some computer';other=await repeatElsewhere(browser,page,changed);
 await expect(other.getByText(/another kind of computer \(Some computer/)).toBeVisible();
 const alert=page.getByRole('alert');
 for(const [content,message] of [['not json','not an experiment file'],['{"tasks":[]}','not an experiment file'],
  [{...file,version:2},'newer version'],[{...file,results:{}},'damaged or incomplete'],
  [{...file,request:{...file.request,tasks:[{...file.request.tasks[0],cpuCores:999}]}},'The workload in this file is not valid']]){
  await openFile(page,content);await expect(alert).toContainText(message);await expect(page.getByRole('button',{name:'Run it again'})).toBeDisabled();
 }
});

const lesson=page=>page.getByRole('region',{name:'Lesson'});
const nextStep=page=>page.getByRole('button',{name:'Next step'}).click();
const letters=row=>row.locator('.lesson-gene').allTextContents();
async function teach(page){await open(page);await nav(page,'Teaching mode').click();await expect(lesson(page).getByRole('heading',{name:'Start with a population'})).toBeVisible();}

test('39 teaching mode explains one generation of every algorithm',async({page})=>{
 await teach(page);
 const learning={SHADE:/The result is written into slot 1/,FIXED:/learns nothing/,FITNESS_ADAPTIVE:/remembers nothing/};
 for(const [algorithm,text] of Object.entries(learning)){
  await page.getByRole('combobox',{name:'Algorithm'}).selectOption(algorithm);
  const view=lesson(page);await expect(view.getByText('Generation 1, step 1 of 11')).toBeVisible();
  await expect(view.locator('.lesson-row:not(.is-header)')).toHaveCount(10);
  for(const title of ['Keep the best','Choose two parents','Set the crossover and mutation rate','Crossover: mix the parents']){await nextStep(page);await expect(view.getByRole('heading',{name:title})).toBeVisible();}
  const [,first,second,child]=await view.locator('.lesson-row').all();
  const [a,b,mixed]=[await letters(first),await letters(second),await letters(child)];
  mixed.forEach((vm,t)=>expect([a[t],b[t]]).toContain(vm));
  await nextStep(page);await expect(view.getByText(/moves from [A-D] to [A-D]/)).toBeVisible();
  await nextStep(page);const parts=await view.getByRole('table',{name:'Fitness'}).locator('tbody tr td:last-child').allTextContents();
  expect(Math.abs(parts.slice(0,5).reduce((sum,v)=>sum+Number(v),0)-Number(parts[5]))).toBeLessThan(0.0004);
  await nextStep(page);await expect(view.getByText('the child gets the place')).toBeVisible();
  await nextStep(page);await expect(view.getByRole('table',{name:'Children'}).locator('tbody tr')).toHaveCount(9);
  await nextStep(page);await expect(view.getByText(text)).toBeVisible();
  await nextStep(page);await expect(view.getByRole('heading',{name:'The next generation'})).toBeVisible();
 }
 await page.getByRole('button',{name:'Next generation',exact:true}).click();
 await expect(lesson(page).getByText('Generation 2, step 1 of 11')).toBeVisible();
 await page.getByText('About this lesson').click();await expect(page.getByText(/All 28 schedules.*are the same/)).toBeVisible();
});
test('40 teaching mode plays, pauses and follows another child',async({page})=>{
 await teach(page);await page.getByRole('combobox',{name:'Speed'}).selectOption('5');
 await page.getByRole('button',{name:'Play',exact:true}).click();
 await expect(lesson(page).getByRole('heading',{name:'Keep the best'})).toBeVisible({timeout:8000});
 await page.getByRole('button',{name:'Pause'}).click();await page.waitForTimeout(5500);
 await expect(lesson(page).getByRole('heading',{name:'Keep the best'})).toBeVisible();
 await page.getByRole('button',{name:/^Step 9:/}).click();
 const other=page.getByRole('button',{name:/^Follow child/}).last();const number=(await other.getAttribute('aria-label')).match(/\d+/)[0];
 await other.click();await expect(page.getByText(`We follow child ${number} of 9.`)).toBeVisible();
 await page.getByRole('button',{name:'Back'}).click();await expect(lesson(page).getByRole('heading',{name:'Keep the best'})).toBeVisible();
});
test('41 teaching mode uses the loaded workload and explains a problem',async({page})=>{
 await teach(page);await expect(page.getByRole('option',{name:/too large/})).toHaveAttribute('disabled','');
 await openSmall(page);await nav(page,'Teaching mode').click();await page.getByRole('combobox',{name:'Workload'}).selectOption('own');
 await expect(lesson(page).locator('.lesson-row').nth(1).locator('.lesson-gene')).toHaveCount(2);
 await expect(page.locator('.lesson-key')).toContainText('vm1');
 await builder(page);await page.getByLabel('task 0 cpuCores').fill('99');
 await nav(page,'Teaching mode').click();await page.getByRole('combobox',{name:'Workload'}).selectOption('own');
 await expect(page.getByRole('alert')).toContainText('no VM meets');
});

const slide=(page,name,value)=>page.getByRole('slider',{name}).fill(String(value));
const ranked=page=>page.getByRole('table',{name:'Ranking'}).locator('tbody tr').evaluateAll(rows=>rows.map(r=>[...r.cells].map(c=>c.textContent)));
async function weigh(page){
 await open(page);await nav(page,'Weight sliders').click();
 await page.getByLabel(/^Seeds/).fill('5');
}
async function runWeights(page){await page.getByRole('button',{name:/^Run (the algorithms|again)/}).click();await expect(page.getByRole('button',{name:'Run again',exact:true})).toBeVisible({timeout:80000});}

test('42 weight sliders change the ranking at once',async({page})=>{
 await weigh(page);await expect(page.getByRole('slider',{name:'Makespan'})).toHaveValue('40');await runWeights(page);
 const file=await saveFile(page);const start=await ranked(page);expect(start).toHaveLength(5);
 for(const [name,group] of [['SHADE','SHADE'],['Min-Min','Min-Min']]){
  const values=file.results.numbers.filter(n=>n.group===group).map(n=>n.fitness);
  expect(Number(start.find(r=>r[1]===name)[2])).toBeCloseTo(values.reduce((a,b)=>a+b)/values.length,3);
 }
 expect(start.reduce((sum,r)=>sum+parseInt(r[3]),0)).toBeGreaterThan(97);
 await slide(page,'Cost',100);await slide(page,'Makespan',0);await slide(page,'Balance',0);
 const cheapest=await ranked(page);const costs=cheapest.map(r=>Number(r[5].slice(1)));
 expect(costs).toEqual([...costs].sort((a,b)=>a-b));expect(cheapest.map(r=>r[1])).not.toEqual(start.map(r=>r[1]));
 await expect(page.getByText(/schedules that were made for makespan 40%, cost 0% and balance 60%/)).toBeVisible();
 await expect(page.getByRole('table',{name:'First place'}).locator('tbody tr')).toHaveCount(3);
 await page.getByRole('button',{name:'Reset the weights'}).click();expect(await ranked(page)).toEqual(start);
 await page.reload();await nav(page,'Weight sliders').click();expect(await ranked(page)).toEqual(start);
});
test('43 running again with a cost weight finds cheaper schedules and is repeated exactly',async({page,browser})=>{
 await weigh(page);await runWeights(page);const before=(await ranked(page)).find(r=>r[1]==='SHADE');
 await slide(page,'Cost',100);await slide(page,'Makespan',50);await slide(page,'Balance',50);
 await page.getByRole('button',{name:'Run again with these weights'}).click();
 await expect(page.getByRole('button',{name:'Run again',exact:true})).toBeVisible({timeout:80000});
 const after=(await ranked(page)).find(r=>r[1]==='SHADE');
 expect(Number(after[5].slice(1))).toBeLessThan(Number(before[5].slice(1)));
 const file=await saveFile(page);expect(file.request.cost.weight).toBe(0.5);
 const other=await repeatElsewhere(browser,page,file);await expect(other.getByText(exact)).toBeVisible();await expect(other.getByText(/^50% of the fitness/)).toBeVisible();
});
test('44 weight sliders explain prices',async({page})=>{
 await weigh(page);await page.getByText('Price of every VM').click();
 const prices=page.locator('.weight-price-grid input');await expect(prices).toHaveCount(10);
 await prices.first().fill('0');await page.getByRole('button',{name:'Run the algorithms'}).click();
 await expect(page.getByRole('alert')).toContainText('Every price per hour must be more than 0');
 // One dollar per 1,000 MIPS makes the same work cost the same everywhere.
 const speeds=await page.locator('.weight-price-grid span').allTextContents();
 for(const [i,text] of speeds.entries())await prices.nth(i).fill(String(Number(text.match(/(\d+) MIPS/)[1])/1000));
 await runWeights(page);await expect(page.getByText(/With these prices every schedule costs the same/)).toBeVisible();
});

test('45 the start page runs the example and shows its result',async({page})=>{
 await open(page);await expect(page.getByText('Loaded now: the example workload, 50 tasks and 10 VMs.')).toBeVisible();
 await page.getByRole('button',{name:'Run it now'}).click();await expect(page.getByRole('heading',{name:'What each VM does over time'})).toBeVisible({timeout:30000});
 await nav(page,'Start here').click();await expect(page.getByText(/^SHADE, 50 tasks and 10 VMs. Fitness 0\.\d+/)).toBeVisible();
 await page.getByRole('button',{name:'Open the result'}).click();await expect(page.getByRole('heading',{name:'Latest result'})).toBeVisible();
 for(const [button,title] of [['Start the lesson','Teaching mode'],['Set up a comparison','Compare algorithms'],['Use a CSV file','Workload'],['Use a real trace','Trace import']]){
  await nav(page,'Start here').click();await page.getByRole('button',{name:button}).click();await expect(page.getByRole('heading',{level:1,name:title})).toBeVisible();
 }
 await openSmall(page);await nav(page,'Start here').click();await expect(page.getByText('Loaded now: your workload, 2 tasks and 2 VMs.')).toBeVisible();
 await page.getByRole('button',{name:'Load the example'}).click();await expect(page.getByText(/the example workload/)).toBeVisible();
});
test('46 one run of each algorithm, and saved runs are compared',async({page})=>{
 await openSmall(page);await compare(page,'One run each');await page.getByRole('button',{name:'Run all three'}).click();
 const table=page.getByRole('table',{name:'One run each'});await expect(table.locator('tbody tr')).toHaveCount(3,{timeout:30000});await expect(page.getByText('All runs used the same workload, seed and settings.')).toBeVisible();
 const fitness=(await table.locator('tbody td:nth-child(5)').allTextContents()).map(Number);expect(fitness).toEqual([...fitness].sort((a,b)=>a-b));
 await builder(page);await page.getByLabel('Random seed').fill('5');await page.getByRole('button',{name:'Run',exact:true}).click();await expect(page.getByText(/with seed 5\./)).toBeVisible({timeout:30000});
 await nav(page,'Saved runs').click();const boxes=page.getByRole('table',{name:'Saved runs'}).getByRole('checkbox');await expect(boxes).toHaveCount(4);
 for(const box of await boxes.all())await box.uncheck();await boxes.nth(0).check();await boxes.nth(1).check();
 await page.getByRole('button',{name:'Compare selected (2)'}).click();await expect(page.getByText(/These runs used different workloads, seeds or settings/)).toBeVisible();await expect(table.locator('tbody tr')).toHaveCount(2);
});

const themeOf=page=>page.evaluate(()=>document.documentElement.dataset.theme);
/** Texts on the page with less than 4.5:1 contrast to the color behind them. */
const hardToRead=page=>page.evaluate(()=>{
 const canvas=document.createElement('canvas').getContext('2d',{willReadFrequently:true});
 const rgba=color=>{canvas.clearRect(0,0,1,1);canvas.fillStyle=color;canvas.fillRect(0,0,1,1);return [...canvas.getImageData(0,0,1,1).data];};
 const light=c=>{const [r,g,b]=c.map(v=>(v/=255)<=.04045?v/12.92:((v+.055)/1.055)**2.4);return .2126*r+.7152*g+.0722*b;};
 const behind=e=>{for(;e;e=e.parentElement){const c=rgba(getComputedStyle(e).backgroundColor);if(c[3]>225)return c;}return [255,255,255];};
 return [...document.querySelectorAll('.studio *')].filter(e=>e.getClientRects().length&&!e.closest('svg,:disabled,.studio-skip')&&[...e.childNodes].some(n=>n.nodeType===3&&n.textContent.trim())).flatMap(e=>{
  const a=light(rgba(getComputedStyle(e).color)),b=light(behind(e)),contrast=(Math.max(a,b)+.05)/(Math.min(a,b)+.05);
  return contrast<4.5?[`${e.textContent.trim().slice(0,40)} ${contrast.toFixed(1)}`]:[];
 });
});
test('47 light and dark mode follow the computer until someone chooses',async({page})=>{
 await page.emulateMedia({colorScheme:'dark'});await open(page);expect(await themeOf(page)).toBe('dark');
 await page.emulateMedia({colorScheme:'light'});await expect(page.getByRole('button',{name:'Dark mode'})).toBeVisible();expect(await themeOf(page)).toBe('light');
 await page.getByRole('button',{name:'Dark mode'}).click();expect(await themeOf(page)).toBe('dark');
 await page.reload();await expect(page.getByRole('button',{name:'Light mode'})).toBeVisible();expect(await themeOf(page)).toBe('dark');
 await page.emulateMedia({colorScheme:'dark'});await page.getByRole('button',{name:'Light mode'}).click();await page.reload();
 await expect(page.getByRole('button',{name:'Dark mode'})).toBeVisible();expect(await themeOf(page)).toBe('light');
 await page.setViewportSize({width:390,height:844});await expect(page.getByRole('button',{name:'Dark mode'})).toBeVisible();
 expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true);
});
for(const mode of ['light','dark'])test(`48 every page is readable in ${mode} mode`,async({page})=>{
 await page.emulateMedia({colorScheme:mode,reducedMotion:'reduce'});await open(page);
 const check=async where=>{await page.mouse.move(0,0);await page.waitForTimeout(250);expect(await hardToRead(page),where).toEqual([]);};
 await check('Start here');await page.getByRole('button',{name:'Run it now'}).click();await expect(page.getByRole('heading',{name:'What each VM does over time'})).toBeVisible({timeout:30000});
 const pages=await page.getByRole('navigation',{name:'Main navigation'}).getByRole('button').allTextContents();expect(pages).toHaveLength(12);
 for(const name of pages){await nav(page,name).click();await check(name);}
 await nav(page,'Teaching mode').click();const next=page.getByRole('button',{name:'Next step'});await expect(next).toBeVisible();
 for(let i=0;i<10;i++){await next.click();await check(`lesson step ${i+2}`);}
 // An impossible task shows the warnings and the error message.
 await builder(page);await page.locator('.edit-table').first().locator('tbody tr').first().locator('input').nth(1).fill('99');
 await page.getByRole('button',{name:'Run',exact:true}).click();await expect(page.getByRole('alert').last()).toBeVisible();await check('error');
 await nav(page,'Workload').click();await check('workload warning');
});
test('49 a chart is downloaded in light colors in dark mode too',async({page})=>{
 await page.emulateMedia({colorScheme:'dark'});await open(page);await page.getByRole('button',{name:'Run it now'}).click();
 await page.getByText('More charts to look at or download').click({timeout:30000});
 await expect(page.locator('#saco-gantt rect').first()).toHaveCSS('fill','rgb(23, 32, 48)');
 const download=page.waitForEvent('download');await page.getByRole('button',{name:'Export SVG'}).first().click();
 const svg=require('fs').readFileSync(await (await download).path(),'utf8');expect(svg).not.toContain('var(');expect(svg).toContain('fill="#ffffff"');
});
test('50 the online version says that it is limited',async({page})=>{
 await open(page);await expect(page.getByText('This online version runs')).toHaveCount(0);
 await page.route('**/api/v1/health',route=>route.fulfill({json:{status:'UP',online:'true'}}));
 await page.route('**/api/v1/comparisons',route=>route.fulfill({status:400,json:{error:'This experiment is 7.8 times too big for the online version.'}}));
 for(const colorScheme of ['light','dark']){
  await page.emulateMedia({colorScheme});await page.reload();await expect(page.getByText('This online version runs')).toBeVisible();
  await page.waitForTimeout(250);expect(await hardToRead(page)).toEqual([]);
 }
 await page.getByRole('button',{name:'Set up a comparison'}).click();await page.getByRole('button',{name:'Start fair comparison'}).click();
 await expect(page.getByRole('alert')).toContainText('7.8 times too big');
});
test('51 the two formulas and the settings of the dissertation',async({page})=>{
 await openSmall(page);await builder(page);const detail=name=>page.locator('.run-detail').filter({hasText:name});
 await expect(detail('Formula')).toContainText('Main formula');await expect(detail('Balance')).toContainText('By VM size');
 await expect(page.getByLabel('Schedules per generation')).toHaveValue('20');await expect(page.getByLabel('Evaluations per run')).toHaveValue('10000');
 await page.getByRole('button',{name:/^Proposal formula/}).click();await expect(detail('Formula')).toContainText('Proposal formula');
 for(const [key,weight] of [['cpu','0.5'],['cpuBalance','0.125'],['ram','0.125'],['fairness','0']])await expect(page.locator('#weight-'+key)).toHaveValue(weight);
 const sent=page.waitForRequest(r=>r.url().endsWith('/api/v1/optimize'));await page.getByRole('button',{name:'Run',exact:true}).click();
 const body=(await sent).postDataJSON();expect(body.weights).toEqual({cpu:0.5,cpuBalance:0.125,ram:0.125,storage:0.125,bandwidth:0.125,fairness:0});
 expect(body).toMatchObject({populationSize:20,maxGenerations:650,maxEvaluations:10000,earlyStop:false,balanceByVmSize:true,capacityAware:true});
 await expect(page.getByText('All four balance values are part of the fitness.')).toBeVisible({timeout:30000});
 // The browser scores an own algorithm in the same way, or the backend refuses the comparison.
 await nav(page,'Your algorithm').click();
 await page.getByLabel('Algorithm script').fill("const name='First that fits';function schedule(p,tools){return p.tasks.map((t,i)=>tools.allowedVms[i][0]);}");
 await page.getByRole('button',{name:'Check script'}).click();await expect(page.getByText('First that fits works.')).toBeVisible();
 await compare(page,'Fair comparison');await page.getByLabel(/Tuning seeds/).fill('2');await page.getByLabel(/Test seeds/).fill('5');
 await page.getByRole('button',{name:'Start fair comparison'}).click();
 await expect(page.getByRole('table',{name:'Test results'}).getByRole('row').filter({hasText:'First that fits'})).toBeVisible({timeout:80000});
});
