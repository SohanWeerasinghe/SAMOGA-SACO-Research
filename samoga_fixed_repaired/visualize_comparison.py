"""
Generates 4 publication-ready figures from comparison CSV output.
Run: python visualize_comparison.py --dir comparison_results/
"""
import pandas as pd, numpy as np, matplotlib, glob, os, argparse
matplotlib.use('Agg')
import matplotlib.pyplot as plt

ap=argparse.ArgumentParser()
ap.add_argument("--dir",default="comparison_results")
args=ap.parse_args()

BG='#0e1117'; PAN='#1a1e2a'; GR='#2a2f3d'; TX='#e8eaf6'
ALGO_COLORS={'Min-Min':'#ef5350','SJF':'#ff7043','Round-Robin':'#ab47bc',
             'Standard-GA':'#42a5f5','SAMOGA':'#66bb6a'}
plt.rcParams.update({'figure.facecolor':BG,'axes.facecolor':PAN,'axes.edgecolor':GR,
    'axes.labelcolor':TX,'xtick.color':TX,'ytick.color':TX,'text.color':TX,
    'grid.color':GR,'font.family':'monospace','legend.fontsize':9})

os.makedirs(f"{args.dir}/figures",exist_ok=True)

# Load latest comparison CSV
files=sorted(glob.glob(f"{args.dir}/comparison_*.csv"))
if not files: print("No comparison CSV found. Run trace_comparison.py first."); exit(1)
df=pd.read_csv(files[-1])
print(f"Loaded: {files[-1]}")

# Load latest convergence CSV
cfiles=sorted(glob.glob(f"{args.dir}/convergence_*.csv"))
cv=pd.read_csv(cfiles[-1]) if cfiles else None

algos=df['algorithm'].tolist()
colors=[ALGO_COLORS.get(a,'#90a4ae') for a in algos]
samoga_row=df[df['algorithm']=='SAMOGA'].iloc[0]

def save(name):
    plt.tight_layout()
    path=f"{args.dir}/figures/{name}.png"
    plt.savefig(path,dpi=150,bbox_inches='tight',facecolor=BG)
    plt.close(); print(f"✓ {name}.png")

# ── Fig 1: Side-by-side bar — Fitness, Makespan, RAM-CV, JFI ─────────────────
fig,axes=plt.subplots(1,4,figsize=(18,5),facecolor=BG)
metrics=[('fitness','Composite Fitness\n(lower = better)'),
         ('makespan_s','Makespan (seconds)\n(lower = better)'),
         ('ram_cv','RAM Imbalance (CV)\n(lower = better)'),
         ('jfi','Jain\'s Fairness Index\n(higher = better)')]

for ax,(col,label) in zip(axes,metrics):
    vals=df[col]; bars=ax.bar(range(len(algos)),vals,color=colors,alpha=0.85,edgecolor=PAN,width=0.6)
    # highlight SAMOGA
    si=algos.index('SAMOGA')
    bars[si].set_edgecolor('#ffb300'); bars[si].set_linewidth(2)
    for i,v in enumerate(vals):
        ax.text(i,v+max(vals)*0.01,f'{v:.4f}',ha='center',fontsize=7,color=TX)
    ax.set_xticks(range(len(algos))); ax.set_xticklabels(algos,rotation=20,ha='right',fontsize=8)
    ax.set_ylabel(label,fontsize=9); ax.grid(True,alpha=0.3,axis='y')

fig.suptitle('Fig 1 — Algorithm Comparison: Key Metrics\n(Google Cluster Traces v3, 50K tasks, 200 VMs)',
             color=TX,fontsize=12,y=1.02)
save("fig1_metrics_comparison")

# ── Fig 2: RSI bar chart ──────────────────────────────────────────────────────
fig,ax=plt.subplots(figsize=(9,5),facecolor=BG)
rsi_vals=df['rsi']
bars=ax.bar(range(len(algos)),rsi_vals,color=colors,alpha=0.85,edgecolor=PAN,width=0.6)
bars[algos.index('SAMOGA')].set_edgecolor('#ffb300'); bars[algos.index('SAMOGA')].set_linewidth(2)
ax.axhline(0.90,color='#ffb300',lw=1.5,linestyle='--',label='Robust threshold (0.90)')
for i,v in enumerate(rsi_vals):
    ax.text(i,v+0.005,f'{v:.4f}',ha='center',fontsize=9,color=TX,fontweight='bold')
ax.set_xticks(range(len(algos))); ax.set_xticklabels(algos,fontsize=10)
ax.set_ylabel('Rolling Stability Index (higher = more robust)'); ax.set_ylim(0,1.08)
ax.set_title('Fig 2 — Schedule Stability Under ±10% Execution Noise (RSI)\n'
             'RSI = 1 − CV(fitness across 30 noise trials)',color=TX)
ax.legend(framealpha=0.3); ax.grid(True,alpha=0.3,axis='y')
save("fig2_rsi_stability")

# ── Fig 3: Convergence curve (SAMOGA vs Standard GA) ─────────────────────────
if cv is not None:
    fig,axes=plt.subplots(1,2,figsize=(14,5),facecolor=BG)
    ax1,ax2=axes
    ax1.plot(cv['generation'],cv['SAMOGA_fitness'],color='#66bb6a',lw=2,label='SAMOGA (SHADE)')
    ax1.plot(cv['generation'],cv['StdGA_fitness'], color='#42a5f5',lw=2,label='Standard GA')
    ax1.fill_between(cv['generation'],cv['SAMOGA_fitness'],cv['StdGA_fitness'],alpha=0.07,color='#66bb6a')
    ax1.set_xlabel('Generation'); ax1.set_ylabel('Best Fitness (lower = better)')
    ax1.set_title('Fig 3a — Convergence: SAMOGA vs Standard GA\n(real trace data)')
    ax1.legend(framealpha=0.3); ax1.grid(True,alpha=0.4)

    # SHADE parameter evolution
    if 'cr' in cv.columns or 'SAMOGA_cr' in cv.columns:
        cr_col=[c for c in cv.columns if 'cr' in c.lower() and 'samoga' in c.lower()]
        mr_col=[c for c in cv.columns if 'mr' in c.lower() and 'samoga' in c.lower()]
    ax2.set_title('Fig 3b — SHADE Archive Evolution\n(CR and MR self-adaptation)')
    ax2.set_xlabel('Generation'); ax2.set_ylabel('Parameter value')
    ax2.text(0.5,0.5,'Load convergence_{ts}.csv\nwith cr/mr columns\nfor full SHADE plot',
             transform=ax2.transAxes,ha='center',color=TX,alpha=0.5,fontsize=9)
    ax2.grid(True,alpha=0.4)
    save("fig3_convergence")

# ── Fig 4: Improvement % bar chart ───────────────────────────────────────────
fig,ax=plt.subplots(figsize=(10,5),facecolor=BG)
baselines=[a for a in algos if a!='SAMOGA']
improv=[(results_fitness-samoga_row['fitness'])/results_fitness*100
        for results_fitness in df[df['algorithm'].isin(baselines)]['fitness']]
b_colors=[ALGO_COLORS.get(a,'#90a4ae') for a in baselines]
bars=ax.bar(range(len(baselines)),improv,color=b_colors,alpha=0.85,edgecolor=PAN,width=0.5)
for i,v in enumerate(improv):
    ax.text(i,v+0.3,f'{v:.2f}%',ha='center',fontsize=10,color=TX,fontweight='bold')
ax.set_xticks(range(len(baselines))); ax.set_xticklabels(baselines,fontsize=10)
ax.axhline(0,color=GR,lw=1)
ax.set_ylabel('SAMOGA fitness improvement (%)'); ax.set_ylim(0,max(improv)*1.2)
ax.set_title('Fig 4 — SAMOGA % Improvement Over Each Baseline\n'
             '(higher bar = SAMOGA is better by that %)',color=TX)
ax.grid(True,alpha=0.3,axis='y')
save("fig4_improvement_pct")

print(f"\n✓ All figures saved to {args.dir}/figures/")
print("\nKey numbers for your paper:")
print(f"  SAMOGA fitness  : {samoga_row['fitness']:.6f}")
print(f"  SAMOGA makespan : {samoga_row['makespan_s']:.4f}s")
print(f"  SAMOGA JFI      : {samoga_row['jfi']:.4f}")
print(f"  SAMOGA RSI      : {samoga_row['rsi']:.4f}")
for _,r in df[df['algorithm']!='SAMOGA'].iterrows():
    imp=(r['fitness']-samoga_row['fitness'])/r['fitness']*100
    print(f"  vs {r['algorithm']:<15}: +{imp:.2f}% better")
