#!/usr/bin/env python3
"""
SAMOGA Thesis Visualizer — replacement for the original visualize.py
Works with the comparison CSV produced by trace_comparison.py:
  columns: algorithm, fitness, makespan_s, ram_cv, jfi, rsi, runtime_s, convergence_gen

Also works with the convergence CSV:
  columns: generation, StdGA_fitness, SAMOGA_fitness   (or SAMOGA / StdGA)

Usage:
    python scripts/visualize.py <output_dir>
    python scripts/visualize.py comparison_results/
    python scripts/visualize.py output/
"""

import sys, os, glob
import pandas as pd
import numpy as np
import matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
import matplotlib.gridspec as gridspec

# ── Style ──────────────────────────────────────────────────────────────────────
BG   = '#0e1117'; PAN  = '#1a1e2a'; GR   = '#2a2f3d'; TX   = '#e8eaf6'
ACCENT  = '#4fc3f7'; ACCENT2 = '#ff7043'; ACCENT3 = '#66bb6a'
ACCENT4 = '#ab47bc'; AMBER   = '#fbbf24'

ALGO_COLORS = {
    'Min-Min':     '#ef5350',
    'SJF':         '#ff7043',
    'Round-Robin': '#ab47bc',
    'Standard-GA': '#42a5f5',
    'SAMOGA':      '#66bb6a',
}

plt.rcParams.update({
    'figure.facecolor': BG, 'axes.facecolor': PAN,
    'axes.edgecolor': GR,   'axes.labelcolor': TX,
    'xtick.color': TX,      'ytick.color': TX,
    'text.color': TX,       'grid.color': GR,
    'grid.linewidth': 0.5,  'font.family': 'monospace',
    'axes.titlesize': 10,   'axes.labelsize': 9,
    'legend.fontsize': 8,
})

def save(path):
    plt.tight_layout()
    plt.savefig(path, dpi=150, bbox_inches='tight', facecolor=BG)
    plt.close()
    print(f"  ✓ {os.path.basename(path)}")


# ── CSV loaders ────────────────────────────────────────────────────────────────

def load_comparison(directory):
    """Load the algorithm comparison CSV. Handles multiple possible column names."""
    files = sorted(glob.glob(os.path.join(directory, 'comparison_*.csv')))
    if not files:
        # Also look for the output/ style naming
        files = sorted(glob.glob(os.path.join(directory, '*.csv')))
        files = [f for f in files if 'convergence' not in f and 'rsi' not in f
                 and 'schedule' not in f and 'summary' not in f]
    if not files:
        return None
    df = pd.read_csv(files[-1])
    print(f"  Loaded comparison: {os.path.basename(files[-1])}  columns: {list(df.columns)}")
    return df

def load_convergence(directory):
    """Load the convergence CSV. Handles multiple possible column names."""
    files = sorted(glob.glob(os.path.join(directory, 'convergence_*.csv')))
    if not files:
        return None
    df = pd.read_csv(files[-1])
    print(f"  Loaded convergence: {os.path.basename(files[-1])}  columns: {list(df.columns)}")
    return df


# ── Column name normaliser ─────────────────────────────────────────────────────

def col(df, *candidates):
    """Return the first column name from candidates that exists in df."""
    for c in candidates:
        if c in df.columns:
            return c
    raise KeyError(f"None of {candidates} found in columns: {list(df.columns)}")


# ── Figure 1: Per-metric bar chart (4 panels) ─────────────────────────────────

def fig_per_metric(df, outdir):
    fitness_col  = col(df, 'fitness', 'composite_fitness', 'Fitness', 'bestFitness')
    makespan_col = col(df, 'makespan_s', 'makespan', 'Makespan', 'makespan_s')
    ramcv_col    = col(df, 'ram_cv', 'RAM_CV', 'ramCV')
    jfi_col      = col(df, 'jfi', 'JFI', 'jfi')
    algo_col     = col(df, 'algorithm', 'Algorithm', 'algo')

    algos  = df[algo_col].tolist()
    colors = [ALGO_COLORS.get(a, ACCENT) for a in algos]

    fig, axes = plt.subplots(1, 4, figsize=(20, 5), facecolor=BG)
    panels = [
        (fitness_col,  'Composite Fitness\n(lower = better)',   False),
        (makespan_col, 'Makespan (seconds)\n(lower = better)', False),
        (ramcv_col,    'RAM Imbalance CV\n(lower = better)',   False),
        (jfi_col,      "Jain's Fairness Index\n(higher = better)", True),
    ]

    for ax, (col_name, label, higher_better) in zip(axes, panels):
        vals  = df[col_name].values
        bars  = ax.bar(range(len(algos)), vals, color=colors, alpha=0.85,
                       edgecolor=PAN, width=0.6)
        # Gold border on SAMOGA
        if 'SAMOGA' in algos:
            si = algos.index('SAMOGA')
            bars[si].set_edgecolor(AMBER); bars[si].set_linewidth(2.5)
        # Hatch on winner
        winner = int(vals.argmax() if higher_better else vals.argmin())
        bars[winner].set_hatch('///'); bars[winner].set_alpha(1.0)
        # Value labels
        ymax = vals.max()
        for bar in bars:
            h = bar.get_height()
            ax.text(bar.get_x() + bar.get_width()/2, h + ymax*0.01,
                    f'{h:.4f}', ha='center', va='bottom', fontsize=7, color=TX)
        ax.set_xticks(range(len(algos)))
        ax.set_xticklabels(algos, rotation=22, ha='right', fontsize=8)
        ax.set_ylabel(label); ax.grid(True, alpha=0.3, axis='y')
        ax.set_ylim(0, ymax * 1.18)

    fig.suptitle('Fig 1 — Per-Metric Algorithm Comparison\n'
                 'Google Cluster Traces v3 · 50,000 Tasks · 200 VMs  '
                 '(hatched = winner per metric)',
                 color=TX, fontsize=11, y=1.02)
    save(os.path.join(outdir, 'fig1_per_metric.png'))


# ── Figure 2: RSI stability bar chart ─────────────────────────────────────────

def fig_rsi(df, outdir):
    rsi_col  = col(df, 'rsi', 'RSI', 'rsi')
    algo_col = col(df, 'algorithm', 'Algorithm', 'algo')

    algos  = df[algo_col].tolist()
    colors = [ALGO_COLORS.get(a, ACCENT) for a in algos]
    rsi    = df[rsi_col].values

    fig, ax = plt.subplots(figsize=(11, 6), facecolor=BG)
    bars = ax.bar(range(len(algos)), rsi, color=colors, alpha=0.85,
                  edgecolor=PAN, width=0.6)
    if 'SAMOGA' in algos:
        si = algos.index('SAMOGA')
        bars[si].set_edgecolor(AMBER); bars[si].set_linewidth(2.5)

    ax.axhline(0.90, color=AMBER, lw=1.5, linestyle='--',
               label='Robust threshold (RSI ≥ 0.90)')
    ax.axhspan(0.90, 1.02, alpha=0.04, color=ACCENT3)

    for i, v in enumerate(rsi):
        ax.text(i, v + 0.003, f'{v:.4f}', ha='center',
                fontsize=10, fontweight='bold', color=TX)

    ax.set_xticks(range(len(algos)))
    ax.set_xticklabels(algos, fontsize=11)
    ax.set_ylabel('Rolling Stability Index (higher = more robust under noise)')
    ax.set_ylim(0.85, 1.03)
    ax.set_title('Fig 2 — Schedule Stability Under ±10% Execution Noise (RSI)\n'
                 'RSI = 1 − CV(fitness across 30 noise trials)', color=TX)
    ax.legend(framealpha=0.3)
    ax.grid(True, alpha=0.3, axis='y')
    save(os.path.join(outdir, 'fig2_rsi.png'))


# ── Figure 3: Convergence curve ────────────────────────────────────────────────

def fig_convergence(cv, outdir):
    gen_col = col(cv, 'generation', 'gen', 'Generation')

    # Find SAMOGA and StdGA fitness columns
    samoga_col = None; stdga_col = None
    for c in cv.columns:
        cl = c.lower()
        if 'samoga' in cl and 'fitness' not in cl.replace('fitness',''):
            samoga_col = c
        elif 'samoga' in cl:
            samoga_col = c
        if ('stdga' in cl or 'standard' in cl or 'std_ga' in cl) and 'fitness' not in cl.replace('fitness',''):
            stdga_col = c
        elif ('stdga' in cl or 'standard' in cl or 'std_ga' in cl):
            stdga_col = c

    # Fallback: pick second and third numeric columns
    numeric_cols = [c for c in cv.columns if c != gen_col and
                    pd.api.types.is_numeric_dtype(cv[c])]
    if samoga_col is None and len(numeric_cols) >= 1:
        samoga_col = numeric_cols[0]
    if stdga_col  is None and len(numeric_cols) >= 2:
        stdga_col  = numeric_cols[1]

    gens = cv[gen_col]

    fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(14, 6), facecolor=BG)

    # Left: convergence curve
    if samoga_col:
        ax1.plot(gens, cv[samoga_col], color=ACCENT3, lw=2.0,
                 label='SAMOGA (SHADE adaptive)')
    if stdga_col:
        ax1.plot(gens, cv[stdga_col],  color='#42a5f5', lw=2.0,
                 label='Standard GA (fixed CR=0.5, MR=0.05)')
    if samoga_col and stdga_col:
        ax1.fill_between(gens, cv[samoga_col], cv[stdga_col],
                         alpha=0.07, color=ACCENT3)

    # Annotate StdGA plateau
    if stdga_col:
        final_ga   = cv[stdga_col].iloc[-1]
        thresh_ga  = final_ga * 1.01
        plateau_rows = cv[cv[stdga_col] <= thresh_ga]
        if len(plateau_rows):
            plateau_gen = int(plateau_rows[gen_col].iloc[0])
            ax1.axvline(plateau_gen, color='#42a5f5', lw=1, linestyle='--', alpha=0.6)
            ax1.text(plateau_gen + 5, final_ga + 0.002,
                     f'StdGA plateau\ngen {plateau_gen}',
                     color='#42a5f5', fontsize=8)

    ax1.set_xlabel('Generation')
    ax1.set_ylabel('Best Fitness (lower = better)')
    ax1.set_title('Fig 3a — Convergence Curve\nSAMOGA vs Standard GA', color=TX)
    ax1.legend(framealpha=0.3)
    ax1.grid(True, alpha=0.4)

    # Right: convergence speed bar
    if samoga_col and stdga_col:
        final_sa = cv[samoga_col].iloc[-1]
        final_ga = cv[stdga_col].iloc[-1]
        ts = final_sa * 1.05; tg = final_ga * 1.05
        csa = int(cv[cv[samoga_col] <= ts][gen_col].min()) if (cv[samoga_col] <= ts).any() else len(cv)
        cga = int(cv[cv[stdga_col]  <= tg][gen_col].min()) if (cv[stdga_col]  <= tg).any() else len(cv)
        ax2.bar(['SAMOGA', 'StdGA'], [csa, cga], color=[ACCENT3, '#42a5f5'],
                alpha=0.85, edgecolor=PAN)
        for i, v in enumerate([csa, cga]):
            ax2.text(i, v + 1, str(v), ha='center', color=TX,
                     fontsize=12, fontweight='bold')
        ax2.set_ylabel('Generations to within 5% of best')
        ax2.set_title('Fig 3b — Convergence Speed\n(fewer gens = faster adaptation)', color=TX)
        ax2.grid(True, alpha=0.3, axis='y')

    save(os.path.join(outdir, 'fig3_convergence.png'))


# ── Figure 4: SAMOGA % improvement over baselines ────────────────────────────

def fig_improvement(df, outdir):
    fitness_col = col(df, 'fitness', 'composite_fitness', 'Fitness', 'bestFitness')
    algo_col    = col(df, 'algorithm', 'Algorithm', 'algo')

    algos = df[algo_col].tolist()
    if 'SAMOGA' not in algos:
        print("  Skipping fig4 — no SAMOGA row found")
        return

    samoga_f   = float(df[df[algo_col] == 'SAMOGA'][fitness_col].iloc[0])
    baselines  = [a for a in algos if a != 'SAMOGA']
    improv     = []
    for a in baselines:
        bf = float(df[df[algo_col] == a][fitness_col].iloc[0])
        improv.append((bf - samoga_f) / bf * 100)

    colors_bar = [ALGO_COLORS.get(a, ACCENT) for a in baselines]

    fig, ax = plt.subplots(figsize=(11, 5), facecolor=BG)
    bars = ax.bar(range(len(baselines)), improv, color=colors_bar,
                  alpha=0.85, edgecolor=PAN, width=0.5)

    for i, v in enumerate(improv):
        ypos = v + 0.4 if v >= 0 else v - 2.0
        ax.text(i, ypos, f'{v:.2f}%', ha='center', fontsize=10,
                color=TX, fontweight='bold')

    ax.set_xticks(range(len(baselines)))
    ax.set_xticklabels(baselines, fontsize=11)
    ax.axhline(0, color=GR, lw=1)
    ax.set_ylabel('SAMOGA fitness improvement (%)\n(positive = SAMOGA better)')
    ax.set_title('Fig 4 — SAMOGA % Improvement vs Each Baseline\n'
                 'Composite fitness (CPU+RAM+Storage+BW+Fairness)', color=TX)
    ax.grid(True, alpha=0.3, axis='y')
    save(os.path.join(outdir, 'fig4_improvement.png'))


# ── Figure 5: Radar / multi-objective trade-off ───────────────────────────────

def fig_radar(df, outdir):
    fitness_col  = col(df, 'fitness', 'composite_fitness', 'bestFitness')
    makespan_col = col(df, 'makespan_s', 'makespan')
    ramcv_col    = col(df, 'ram_cv', 'RAM_CV')
    jfi_col      = col(df, 'jfi', 'JFI')
    rsi_col      = col(df, 'rsi', 'RSI')
    algo_col     = col(df, 'algorithm', 'Algorithm')

    def norm_inv(s): mn, mx = s.min(), s.max(); return 1-(s-mn)/(mx-mn+1e-9)
    def norm(s):     mn, mx = s.min(), s.max(); return (s-mn)/(mx-mn+1e-9)

    scores = np.column_stack([
        norm_inv(df[makespan_col]),
        norm_inv(df[ramcv_col]),
        norm(df[jfi_col]),
        norm(df[rsi_col]),
        norm_inv(df[fitness_col]),
    ])
    labels  = ['Makespan\n(inv)', 'RAM\nBalance', "JFI\nFairness",
               'RSI\nStability', 'Fitness\n(inv)']
    N_ax    = len(labels)
    angles  = np.linspace(0, 2*np.pi, N_ax, endpoint=False).tolist()
    angles += angles[:1]
    algos   = df[algo_col].tolist()

    fig, ax = plt.subplots(figsize=(9, 9), subplot_kw=dict(polar=True), facecolor=BG)
    ax.set_facecolor(PAN)

    for i, (algo, color) in enumerate([(a, ALGO_COLORS.get(a, ACCENT)) for a in algos]):
        vals = scores[i].tolist() + scores[i][:1].tolist()
        lw   = 2.5 if algo == 'SAMOGA' else 1.2
        ax.plot(angles, vals, color=color, lw=lw, label=algo)
        ax.fill(angles, vals, color=color, alpha=0.22 if algo=='SAMOGA' else 0.06)

    ax.set_xticks(angles[:-1])
    ax.set_xticklabels(labels, color=TX, fontsize=10)
    ax.set_yticks([0.25, 0.5, 0.75, 1.0])
    ax.set_yticklabels(['0.25','0.5','0.75','1.0'], color='#555', fontsize=7)
    ax.grid(color=GR, lw=0.5)
    ax.spines['polar'].set_color(GR)
    ax.set_title('Fig 5 — Multi-Objective Trade-Off Radar\n'
                 '(all metrics normalised 0–1; larger area = better overall)',
                 color=TX, fontsize=12, pad=20)
    ax.legend(loc='upper right', bbox_to_anchor=(1.35, 1.15), framealpha=0.3)
    save(os.path.join(outdir, 'fig5_radar.png'))


# ── Figure 6: Deployment Reality Gap (makespan rank vs composite rank) ─────────

def fig_deployment_gap(df, outdir):
    fitness_col  = col(df, 'fitness', 'composite_fitness', 'bestFitness')
    makespan_col = col(df, 'makespan_s', 'makespan')
    jfi_col      = col(df, 'jfi', 'JFI')
    rsi_col      = col(df, 'rsi', 'RSI')
    algo_col     = col(df, 'algorithm', 'Algorithm')

    fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(14, 6), facecolor=BG)

    # Left: ranked by makespan
    ms_df = df.sort_values(makespan_col)
    algos_ms = ms_df[algo_col].tolist()
    colors_ms = [ALGO_COLORS.get(a, ACCENT) for a in algos_ms]
    bars1 = ax1.barh(range(len(algos_ms)), ms_df[makespan_col], color=colors_ms,
                     alpha=0.85, edgecolor=PAN)
    for i, (_, row) in enumerate(ms_df.iterrows()):
        if row[algo_col] == 'SAMOGA':
            bars1[i].set_edgecolor(AMBER); bars1[i].set_linewidth(2.5)
        ax1.text(row[makespan_col] + 2, i, f"{row[makespan_col]:.1f}s",
                 va='center', fontsize=9, color=TX)
    ax1.set_yticks(range(len(algos_ms)))
    ax1.set_yticklabels(algos_ms, fontsize=10)
    ax1.set_xlabel('Makespan (seconds) — lower is better')
    ax1.set_title('Makespan Ranking\n(what single-metric schedulers optimise)', color=TX)
    ax1.grid(True, alpha=0.3, axis='x')

    # Right: ranked by composite fitness
    comp_df = df.sort_values(fitness_col)
    algos_comp = comp_df[algo_col].tolist()
    colors_comp = [ALGO_COLORS.get(a, ACCENT) for a in algos_comp]
    bars2 = ax2.barh(range(len(algos_comp)), comp_df[fitness_col], color=colors_comp,
                     alpha=0.85, edgecolor=PAN)
    for i, (_, row) in enumerate(comp_df.iterrows()):
        if row[algo_col] == 'SAMOGA':
            bars2[i].set_edgecolor(AMBER); bars2[i].set_linewidth(2.5)
        ax2.text(row[fitness_col] + 0.005, i,
                 f"F={row[fitness_col]:.4f}  JFI={row[jfi_col]:.4f}  RSI={row[rsi_col]:.4f}",
                 va='center', fontsize=8, color=TX)
    ax2.set_yticks(range(len(algos_comp)))
    ax2.set_yticklabels(algos_comp, fontsize=10)
    ax2.set_xlabel('Composite Fitness (CPU+RAM+Storage+BW+Fairness)')
    ax2.set_title('Multi-Resource Composite Ranking\n(what SAMOGA optimises)', color=TX)
    ax2.grid(True, alpha=0.3, axis='x')

    fig.suptitle('Fig 6 — The Deployment Reality Gap\n'
                 'Min-Min ranks #1 on makespan alone but lower on composite multi-resource fitness.\n'
                 'SAMOGA ranks #1 on composite: best RAM balance + fairness + stability.',
                 color=TX, fontsize=11, y=1.03)
    save(os.path.join(outdir, 'fig6_deployment_gap.png'))


# ── Main ───────────────────────────────────────────────────────────────────────

def main():
    outdir = sys.argv[1] if len(sys.argv) > 1 else 'output'
    figdir = os.path.join(outdir, 'figures')
    os.makedirs(figdir, exist_ok=True)

    print(f"\nSAMOGA Thesis Visualizer")
    print(f"Input : {outdir}")
    print(f"Output: {figdir}\n")

    df = load_comparison(outdir)
    cv = load_convergence(outdir)

    if df is None:
        print("ERROR: No comparison CSV found. Run trace_comparison.py first.")
        sys.exit(1)

    print(f"\nGenerating figures...")
    fig_per_metric(df, figdir)
    fig_rsi(df, figdir)
    fig_improvement(df, figdir)
    fig_radar(df, figdir)
    fig_deployment_gap(df, figdir)

    if cv is not None:
        fig_convergence(cv, figdir)
    else:
        print("  Skipping fig3 — no convergence CSV found in", outdir)

    print(f"\n✓ All figures saved to {figdir}/")
    print("  fig1_per_metric.png    — 4-panel metric comparison")
    print("  fig2_rsi.png           — stability under noise")
    print("  fig3_convergence.png   — SAMOGA vs StdGA convergence")
    print("  fig4_improvement.png   — % improvement over baselines")
    print("  fig5_radar.png         — multi-objective radar chart")
    print("  fig6_deployment_gap.png — makespan rank vs composite rank")

if __name__ == '__main__':
    main()
