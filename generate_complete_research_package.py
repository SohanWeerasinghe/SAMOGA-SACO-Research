import csv
import math
import shutil
import zipfile
from pathlib import Path
from collections import defaultdict

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from scipy.stats import t
from reportlab.platypus import (
    SimpleDocTemplate, Paragraph, Spacer, Table,
    TableStyle, PageBreak, Image, KeepTogether
)
from reportlab.lib import colors
from reportlab.lib.styles import getSampleStyleSheet
from reportlab.lib.enums import TA_CENTER
from reportlab.lib.units import inch

BASE = Path("experiments/weight-sensitivity-60seeds-budget10000")
OUT = BASE / "complete_research_package"

if OUT.exists():
    raise SystemExit("STOP: Complete research package already exists.")

OUT.mkdir(parents=True)
CHARTS = OUT / "charts"
TABLES = OUT / "tables"
CHARTS.mkdir()
TABLES.mkdir()

metrics = {
    "fitness": ("Composite Fitness", "Lower is better"),
    "makespan": ("Normalized Makespan", "Lower is better"),
    "ram_cv": ("RAM Imbalance CV", "Lower is better"),
    "storage_cv": ("Storage Imbalance CV", "Lower is better"),
    "bandwidth_cv": ("Bandwidth Imbalance CV", "Lower is better"),
    "fairness_penalty": ("Fairness Penalty", "Lower is better"),
    "rsi": ("Resource Satisfaction Index", "Higher is better"),
}

algorithms = {
    "shade": ("SHADE", "#1769aa", "o"),
    "fixed": ("FIXED", "#d97706", "s"),
    "adaptive": ("ADAPTIVE", "#198754", "^"),
}

weights = (30, 40, 50)

def read_csv(path):
    with path.open(newline="") as f:
        return list(csv.DictReader(f))

stats = read_csv(BASE / "descriptive_statistics.csv")
wilcoxon = read_csv(BASE / "wilcoxon_holm_results.csv")
sensitivity = read_csv(BASE / "weight_sensitivity_tests.csv")

lookup = {
    (int(r["weight"]), r["algorithm"], r["metric"]): r
    for r in stats
}

# Copy statistical evidence without altering originals.
for filename in (
    "descriptive_statistics.csv",
    "wilcoxon_holm_results.csv",
    "weight_sensitivity_tests.csv",
):
    shutil.copy2(BASE / filename, TABLES / filename)

# Create publication-ready mean +/- SD tables.
for weight in weights:
    path = TABLES / f"summary_weight_{weight}.csv"
    with path.open("x", newline="") as f:
        writer = csv.writer(f)
        writer.writerow(["Metric", "SHADE mean +/- SD",
                         "FIXED mean +/- SD", "ADAPTIVE mean +/- SD"])
        for metric, (label, _) in metrics.items():
            cells = []
            for alg in algorithms:
                r = lookup[(weight, alg, metric)]
                cells.append(
                    f"{float(r['mean']):.6f} +/- {float(r['std']):.6f}"
                )
            writer.writerow([label, *cells])

# Generate seven comparison charts.
for metric, (label, direction) in metrics.items():
    fig, ax = plt.subplots(figsize=(8.5, 5.3))

    for alg, (name, color, marker) in algorithms.items():
        means = []
        errors = []
        for weight in weights:
            r = lookup[(weight, alg, metric)]
            n = int(r["n"])
            means.append(float(r["mean"]))
            errors.append(
                t.ppf(0.975, n - 1)
                * float(r["std"]) / math.sqrt(n)
            )

        ax.errorbar(
            weights, means, yerr=errors,
            label=name, color=color, marker=marker,
            linewidth=2, markersize=7, capsize=4
        )

    ax.set_title(f"{label} vs Makespan Objective Weight",
                 fontsize=13, fontweight="bold")
    ax.set_xlabel("Makespan Objective Weight (%)")
    ax.set_ylabel(f"Mean {label} ({direction})")
    ax.set_xticks(weights, ["30%", "40%", "50%"])
    ax.grid(alpha=0.25, linestyle="--")
    ax.legend(frameon=False)
    fig.tight_layout()

    fig.savefig(CHARTS / f"{metric}.png", dpi=300)
    fig.savefig(CHARTS / f"{metric}.pdf")
    plt.close(fig)

# Research report.
styles = getSampleStyleSheet()
styles["Title"].alignment = TA_CENTER

report = OUT / "SAMOGA_SACO_Weight_Sensitivity_Report.pdf"
doc = SimpleDocTemplate(
    str(report), pagesize=(595, 842),
    rightMargin=40, leftMargin=40,
    topMargin=40, bottomMargin=40
)
story = []

def heading(text):
    story.append(Paragraph(text, styles["Heading2"]))
    story.append(Spacer(1, 8))

def paragraph(text):
    story.append(Paragraph(text, styles["BodyText"]))
    story.append(Spacer(1, 10))

def make_table(data, widths=None):
    table = Table(data, colWidths=widths, repeatRows=1)
    table.setStyle(TableStyle([
        ("BACKGROUND", (0, 0), (-1, 0), colors.HexColor("#16324f")),
        ("TEXTCOLOR", (0, 0), (-1, 0), colors.white),
        ("FONTNAME", (0, 0), (-1, 0), "Helvetica-Bold"),
        ("FONTSIZE", (0, 0), (-1, -1), 8),
        ("BOTTOMPADDING", (0, 0), (-1, 0), 9),
        ("TOPPADDING", (0, 0), (-1, 0), 9),
        ("ROWBACKGROUNDS", (0, 1), (-1, -1),
         [colors.white, colors.HexColor("#edf3f8")]),
        ("GRID", (0, 0), (-1, -1), 0.3, colors.lightgrey),
        ("VALIGN", (0, 0), (-1, -1), "MIDDLE"),
    ]))
    story.append(table)
    story.append(Spacer(1, 16))

story.append(Paragraph(
    "SAMOGA-SACO Weight Sensitivity Study",
    styles["Title"]
))
paragraph(
    "Alibaba 2018 workload | 1,000 tasks | 10 VMs | "
    "60 matched seeds | 3 algorithms | 3 weight configurations"
)
paragraph(
    "540 experimental runs, each with 10,000 objective evaluations. "
    "Makespan weights: 30%, 40%, 50%. "
    "Other objective weights scaled proportionally."
)

heading("1. Experimental Design")
paragraph(
    "Algorithms: SHADE, FIXED and FITNESS_ADAPTIVE. "
    "Evaluation budget: 10,000. Population: 20. "
    "Maximum generations: 650. Convergence stopping disabled. "
    "Comparisons use matched random seeds."
)

heading("2. Descriptive Statistics")
for weight in weights:
    story.append(Paragraph(
        f"Makespan Objective Weight: {weight}%",
        styles["Heading3"]
    ))
    data = [["Metric", "SHADE", "FIXED", "ADAPTIVE"]]
    for metric, (label, _) in metrics.items():
        data.append([
            label,
            *[
                f"{float(lookup[(weight, alg, metric)]['mean']):.5f}"
                for alg in algorithms
            ]
        ])
    make_table(data, [190, 105, 105, 105])

heading("3. Algorithm Statistical Comparisons")
paragraph(
    "Two-sided paired Wilcoxon signed-rank tests were conducted "
    "for composite fitness. Holm correction was applied separately "
    "within each weight configuration (three comparisons)."
)

data = [["Weight", "Comparison", "Holm p", "Significant"]]
for r in wilcoxon:
    data.append([
        f"{r['weight']}%",
        f"{r['algorithm_a'].upper()} vs {r['algorithm_b'].upper()}",
        f"{float(r['p_holm']):.5g}",
        "Yes" if str(r["significant_005"]).lower() == "true" else "No"
    ])
make_table(data, [65, 220, 105, 105])

heading("4. Weight Sensitivity Statistical Tests")
paragraph(
    "Within-algorithm 30% versus 50% comparisons used paired "
    "Wilcoxon signed-rank tests with Holm correction across 18 tests."
)
data = [["Algorithm", "Metric", "Holm p", "Significant"]]
for r in sensitivity:
    data.append([
        r["algorithm"].upper(),
        r["metric"],
        f"{float(r['p_holm']):.5g}",
        "Yes" if str(r["significant_005"]).lower() == "true" else "No"
    ])
make_table(data, [95, 190, 110, 110])

heading("5. Interpretation")
paragraph(
    "FIXED achieved the lowest mean composite fitness and normalized "
    "makespan in all three weight configurations. "
    "SHADE achieved lower mean RAM, storage and bandwidth imbalance, "
    "as well as lower fairness penalties, in all configurations."
)
paragraph(
    "At the 40% baseline, paired statistical tests supported "
    "significant SHADE advantages in RAM, storage, bandwidth balancing "
    "and fairness, while FIXED had significantly lower makespan. "
    "The RSI difference was not statistically significant."
)
paragraph(
    "Increasing the makespan weight from 30% to 50% significantly "
    "reduced makespan and increased RAM imbalance for all three "
    "algorithms. These findings indicate a trade-off between "
    "completion time and resource balancing."
)
paragraph(
    "Composite fitness values should not be compared directly "
    "between different objective weight configurations, because "
    "the objective function changes."
)

heading("6. Research Charts")
for metric, (label, _) in metrics.items():
    story.append(PageBreak())
    story.append(Paragraph(label, styles["Heading2"]))
    story.append(Spacer(1, 14))
    story.append(Image(
        str(CHARTS / f"{metric}.png"),
        width=7.0 * inch,
        height=4.36 * inch
    ))
    paragraph(
        "Error bars represent 95% Student-t confidence intervals "
        "for the mean (n=60 per algorithm and weight)."
    )

doc.build(story)

# Standalone text summary.
summary = OUT / "research_findings.txt"
summary.write_text(
    "SAMOGA-SACO WEIGHT SENSITIVITY STUDY\n"
    "===================================\n\n"
    "Runs: 540 | Seeds: 60 | Objective evaluations per run: 10000\n"
    "Algorithms: SHADE, FIXED, FITNESS_ADAPTIVE\n"
    "Makespan weights: 30%, 40%, 50%\n\n"
    "KEY FINDINGS\n"
    "1. FIXED has the lowest mean composite fitness at every weight.\n"
    "2. FIXED has the lowest mean normalized makespan at every weight.\n"
    "3. SHADE has the lowest mean RAM, storage, bandwidth imbalance "
    "and fairness penalty at every weight.\n"
    "4. At 40%, the SHADE resource-balancing and fairness advantages "
    "over FIXED are statistically significant.\n"
    "5. Increasing makespan weight from 30% to 50% significantly "
    "reduces makespan and increases RAM imbalance for all algorithms.\n"
    "6. RSI differences at the 40% baseline are not statistically "
    "significant between SHADE and FIXED.\n"
    "7. Raw composite fitness values across different weight "
    "configurations are not directly comparable.\n",
    encoding="utf-8"
)

# ZIP the package.
archive = BASE / "SAMOGA_SACO_Complete_Research_Package.zip"
if archive.exists():
    raise SystemExit("STOP: ZIP already exists. Package files preserved.")

with zipfile.ZipFile(archive, "x", zipfile.ZIP_DEFLATED) as z:
    for path in sorted(OUT.rglob("*")):
        if path.is_file():
            z.write(path, arcname=path.relative_to(BASE))

print("\n===== COMPLETE RESEARCH PACKAGE =====")
print("STATUS: SUCCESS")
print("Research runs analyzed: 540")
print("Charts: 7 PNG + 7 PDF")
print("Statistical CSVs: 3")
print("Summary CSVs: 3")
print("Research report:", report)
print("Findings summary:", summary)
print("ZIP package:", archive)
print("Original experimental data: UNCHANGED")
