const {test,expect} = require('@playwright/test');
const nav = (page,name) => page.getByRole('navigation',{name:'Main navigation'}).getByRole('button',{name,exact:true});
async function open(page){await page.goto('/');await expect(nav(page,'Overview')).toBeVisible();}
async function builder(page){await nav(page,'Experiment builder').click();await expect(page.getByRole('heading',{name:'Experiment builder'})).toBeVisible();}
async function run(page){await builder(page);await page.getByRole('button',{name:'Run experiment'}).click();await expect(page.getByText('COMPLETED',{exact:false}).first()).toBeVisible({timeout:90000});}

test('01 overview and backend connectivity',async({page,request})=>{
 await open(page);await expect(page.getByRole('heading',{name:/Scheduling intelligence/})).toBeVisible();
 const r=await request.get('/api/v1/health');expect(r.ok()).toBeTruthy();expect((await r.json()).status).toBe('UP');
});
test('02 all eight navigation destinations',async({page})=>{
 await open(page);
 for(const label of ['Experiment builder','Results & analysis','Experiment history','Comparison lab','Workload manager','Multi-seed experiments','Fair comparison','Overview']){
  await nav(page,label).click();await expect(page.getByRole('heading',{name:label,exact:label!=='Overview'}).first()).toBeVisible().catch(async()=>{
   if(label!=='Overview')throw new Error('Missing heading: '+label);
   await expect(page.getByRole('heading',{name:/Scheduling intelligence/})).toBeVisible();
  });
 }
});
test('03 algorithm selection and editable inputs',async({page})=>{
 await open(page);await builder(page);
 for(const a of ['FIXED','FITNESS_ADAPTIVE','SHADE']){await page.getByRole('button',{name:new RegExp('^'+a)}).click();await expect(page.locator('.run-detail').filter({hasText:'Algorithm'})).toContainText(a);}
 await page.getByLabel('Random seed').fill('934');await expect(page.locator('.run-detail').filter({hasText:'Seed'})).toContainText('934');
});
test('04 add and remove task and VM',async({page})=>{
 await open(page);await builder(page);
 await page.getByRole('button',{name:'Add task'}).click();await expect(page.getByLabel('task 2 ID')).toBeVisible();
 await page.getByRole('button',{name:/Remove task/}).last().click();await expect(page.getByLabel('task 2 ID')).toHaveCount(0);
 await page.getByRole('button',{name:'Add VM'}).click();await expect(page.getByLabel('VM 2 ID')).toBeVisible();
 await page.getByRole('button',{name:/Remove VM/}).last().click();await expect(page.getByLabel('VM 2 ID')).toHaveCount(0);
});
test('05 invalid weights prevent submission',async({page})=>{
 await open(page);await builder(page);await page.locator('#weight-cpu').fill('0.8');
 await expect(page.getByText('Weights must total 1.000')).toBeVisible();await expect(page.getByRole('button',{name:'Run experiment'})).toBeDisabled();
});
test('06 invalid advanced JSON reports error',async({page})=>{
 await open(page);await builder(page);await page.getByRole('button',{name:/Advanced JSON editor/}).click();
 await page.getByLabel('Experiment JSON').fill('{not-json');await page.getByRole('button',{name:'Apply JSON'}).click();
 await expect(page.getByRole('alert')).toBeVisible();
});
test('07 live optimization and results',async({page})=>{
 await open(page);await run(page);await nav(page,'Results & analysis').click();
 await expect(page.getByRole('heading',{name:'Results & analysis'})).toBeVisible();
 await expect(page.getByText('Task assignments & validation')).toBeVisible();
 await expect(page.getByText('Reserved resource utilization')).toBeVisible();
 await expect(page.getByRole('button',{name:'Export full JSON'})).toBeVisible();
});
test('08 seven visualization panels and SVG export',async({page})=>{
 await open(page);await run(page);
 await page.getByText('Execution visualizations · 7 interactive diagrams').click();
 await expect(page.getByRole('heading',{name:'SACO Visualization Studio'})).toBeVisible();
 for(const title of ['Execution Gantt chart','Task-to-VM assignment','Four-resource utilization','Scheduling event timeline','Algorithm comparison','Fitness convergence','SACO system architecture'])await expect(page.getByRole('heading',{name:title})).toBeVisible();
 await expect(page.locator('#saco-gantt')).toBeVisible();await expect(page.locator('#saco-assignment')).toBeVisible();await expect(page.locator('#saco-utilization')).toBeVisible();await expect(page.locator('#saco-events')).toBeVisible();
 const download=page.waitForEvent('download');await page.locator('.sv-panel').filter({has:page.getByRole('heading',{name:'Execution Gantt chart'})}).getByRole('button',{name:'Export SVG'}).click();expect((await download).suggestedFilename()).toMatch(/\.svg$/);
});
test('09 visualization tab filters',async({page})=>{
 await open(page);await run(page);await page.getByText('Execution visualizations · 7 interactive diagrams').click();
 await page.getByRole('group',{name:'Visualization filter'}).getByRole('button',{name:'Architecture'}).click();
 await expect(page.getByRole('heading',{name:'SACO system architecture'})).toBeVisible();
 await expect(page.getByRole('heading',{name:'Execution Gantt chart'})).toHaveCount(0);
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
  await page.reload();await nav(page,'Experiment history').click();
 await expect(page.getByRole('heading',{name:'Experiment history'})).toBeVisible();
 await expect(page.locator('table tbody tr').first()).toBeVisible({timeout:15000});
});
test('11 workload manager CSV import and validation',async({page})=>{
 await open(page);await nav(page,'Workload manager').click();
 await expect(page.getByText('Workload validation passed.')).toBeVisible();
 const csv='id,cpuCores,ramMb,storageMb,bandwidthMbps,lengthMI,arrivalSeconds\nt100,0.5,1024,100,10,1000,0\n';
 await page.locator('input[type=file]').first().setInputFiles({name:'tasks.csv',mimeType:'text/csv',buffer:Buffer.from(csv)});
 await expect(page.getByText('1 tasks · 2 VMs')).toBeVisible();
});
test('12 invalid CSV shows validation error',async({page})=>{
 await open(page);await nav(page,'Workload manager').click();
 await page.locator('input[type=file]').first().setInputFiles({name:'invalid.csv',mimeType:'text/csv',buffer:Buffer.from('id,cpuCores\nt1,1\n')});
 await expect(page.getByText(/Missing columns|validation issue|CSV/i).last()).toBeVisible();
});
test('13 browser-local dataset save survives reload',async({page})=>{
 await open(page);await nav(page,'Workload manager').click();
 await page.getByLabel('Dataset name').fill('E2E dataset');
 await page.getByRole('button',{name:/Save dataset/i}).click();
 await expect(page.getByText('E2E dataset').first()).toBeVisible();await page.reload();await nav(page,'Workload manager').click();await expect(page.getByText('E2E dataset').first()).toBeVisible();
});
test('14 one-seed three-algorithm batch and persistence',async({page})=>{
 await open(page);await nav(page,'Multi-seed experiments').click();
 await page.getByLabel('Starting seed').fill('12345');await page.getByLabel(/Number of seeds/).fill('1');
 await page.getByRole('button',{name:'Start multi-seed experiment'}).click();
 await expect(page.getByText(/3 total runs/)).toBeVisible();
 await expect(page.getByText(/COMPLETE|Completed/i).last()).toBeVisible({timeout:120000});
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
  await page.reload();await nav(page,'Multi-seed experiments').click();await expect(page.locator('table tbody tr').first()).toBeVisible({timeout:15000});
});
test('15 frontend API failure gives user feedback',async({page})=>{
 await page.route('**/api/v1/optimize',route=>route.fulfill({status:503,contentType:'application/json',body:JSON.stringify({message:'E2E simulated outage'})}));
 await open(page);await builder(page);await page.getByRole('button',{name:'Run experiment'}).click();
 await expect(page.getByRole('alert')).toContainText('E2E simulated outage',{timeout:15000});
});
test('16 mobile viewport has usable navigation and no document overflow',async({page})=>{
 await page.setViewportSize({width:390,height:844});await open(page);
 await expect(nav(page,'Experiment builder')).toBeVisible();await nav(page,'Experiment builder').click();
 await expect(page.getByRole('heading',{name:'Experiment builder'})).toBeVisible();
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
 await open(page);for(const label of ['Experiment builder','Workload manager','Multi-seed experiments','Experiment history','Overview'])await nav(page,label).click();
 expect(errors).toEqual([]);
});
test('19 fair comparison tunes, tests and reports a verdict',async({page})=>{
 await open(page);await nav(page,'Fair comparison').click();
 await page.getByRole('button',{name:'Load example workload'}).click();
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
 await page.reload();await nav(page,'Fair comparison').click();await expect(page.getByRole('heading',{name:'Result'})).toBeVisible();
});
test('20 fair comparison can be stopped',async({page})=>{
 await open(page);await nav(page,'Fair comparison').click();
 await page.getByRole('button',{name:'Load example workload'}).click();
 await page.getByLabel(/Tuning seeds/).fill('30');await page.getByLabel(/Test seeds/).fill('60');
 await page.getByRole('button',{name:'Start fair comparison'}).click();
 await page.getByRole('button',{name:'Stop'}).click();
 await expect(page.getByText('The comparison was stopped.')).toBeVisible({timeout:15000});
 await expect(page.getByRole('button',{name:'Start fair comparison'})).toBeEnabled();
});
