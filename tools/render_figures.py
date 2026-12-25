"""Render publication figures from included evidence. No Android or physical test is run."""
from __future__ import annotations

import json
from pathlib import Path

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.patches import FancyArrowPatch, Rectangle

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "visuals"
OUT.mkdir(exist_ok=True)
NAVY = "#183748"
TEAL = "#137C87"
AMBER = "#AD5A1A"
GRAY = "#596A72"
PALE = "#E9F4F4"
LIGHT = "#F4F7F7"

plt.rcParams.update(
    {
        "font.family": "DejaVu Sans",
        "font.size": 11,
        "text.color": NAVY,
        "axes.labelcolor": NAVY,
        "axes.edgecolor": GRAY,
        "xtick.color": NAVY,
        "ytick.color": NAVY,
        "svg.fonttype": "none",
        "savefig.facecolor": "white",
    }
)


def save(fig: plt.Figure, name: str) -> None:
    fig.savefig(OUT / name, format="svg", bbox_inches="tight", pad_inches=0.24, metadata={"Date": None})
    plt.close(fig)


def box(ax, x, y, w, h, title, detail, color=PALE):
    ax.add_patch(Rectangle((x, y), w, h, facecolor=color, edgecolor=TEAL, linewidth=1.3))
    ax.text(x + 0.12, y + h - 0.22, title, ha="left", va="top", fontsize=12, weight="bold")
    ax.text(x + 0.12, y + h - 0.57, detail, ha="left", va="top", fontsize=9.2, linespacing=1.35)


def arrow(ax, start, end, color=GRAY):
    ax.add_patch(FancyArrowPatch(start, end, arrowstyle="-|>", mutation_scale=12, lw=1.5, color=color))


def architecture() -> None:
    fig, ax = plt.subplots(figsize=(14, 5.5))
    ax.set(xlim=(0, 14), ylim=(0, 5.5))
    ax.axis("off")
    ax.text(0, 5.33, "RC9 implemented pipeline", fontsize=17, weight="bold", va="top")
    ax.text(0, 4.96, "Observation layers retain media-time and image-space meaning; physical interpretation is gated.", fontsize=10.5)
    box(ax, 0.0, 1.80, 1.82, 2.2, "Local input", "Record / import\nvideo + audio\noriginal preserved")
    box(ax, 2.28, 3.05, 2.28, 1.35, "Video decode", "Y plane, frame PTS\ndirect luma sample")
    box(ax, 2.28, 1.40, 2.28, 1.35, "Audio decode", "PCM, audio PTS\n10 ms bins")
    box(ax, 5.05, 3.05, 2.30, 1.35, "Visual evidence", "features, background\ncomparison, regions")
    box(ax, 5.05, 1.40, 2.30, 1.35, "Acoustic evidence", "RMS, transient and\nFFT/modal candidates")
    box(ax, 7.80, 2.08, 2.25, 1.70, "Hypotheses", "anonymous image motion\nsource-unresolved audio\nuncertain timing")
    box(ax, 10.50, 2.08, 1.75, 1.70, "Conditional", "body/clock/scene\ngates; mass ratio\nor restitution", color="#FFF4EA")
    box(ax, 12.65, 2.08, 1.33, 1.70, "Output", "Results\nwithholds\nHistory", color=LIGHT)
    arrow(ax, (1.82, 3.3), (2.28, 3.65))
    arrow(ax, (1.82, 2.45), (2.28, 2.05))
    arrow(ax, (4.56, 3.72), (5.05, 3.72))
    arrow(ax, (4.56, 2.07), (5.05, 2.07))
    arrow(ax, (7.35, 3.70), (7.80, 3.30))
    arrow(ax, (7.35, 2.07), (7.80, 2.57))
    arrow(ax, (10.05, 2.93), (10.50, 2.93))
    arrow(ax, (12.25, 2.93), (12.65, 2.93))
    ax.axvline(10.26, 0.20, 0.84, color=AMBER, linestyle="--", lw=1)
    ax.text(10.37, 1.52, "Interpretation boundary", rotation=90, color=AMBER, fontsize=8.7)
    ax.text(0, 0.60, "Separate offline P26/P27 evaluators and synthetic references score outputs; they are not production stages.", fontsize=9.8, color=GRAY)
    save(fig, "architecture.svg")


def identifiability() -> None:
    fig, axes = plt.subplots(1, 2, figsize=(12.8, 4.4), gridspec_kw={"width_ratios": [1, 1.2]})
    fig.suptitle("Two structural ambiguities (theoretical illustrations)", fontsize=16, weight="bold")
    ax = axes[0]
    ax.plot([0.3, 3], [0.3, 3], color=TEAL, lw=3)
    ax.scatter([0.9, 2.3], [0.9, 2.3], color=AMBER, s=85, zorder=3)
    ax.annotate("pair 1", (0.9, 0.9), xytext=(1.1, 0.55), fontsize=10)
    ax.annotate("pair 2", (2.3, 2.3), xytext=(1.67, 2.63), fontsize=10)
    ax.set(xlim=(0, 3.3), ylim=(0, 3.3), xlabel="effective mass (relative units)", ylabel="effective stiffness (relative units)")
    ax.set_title("One ideal frequency, many k/m pairs", fontsize=12)
    ax.set_xticks([])
    ax.set_yticks([])
    ax.text(0.08, 0.88, r"$f=(2\pi)^{-1}\sqrt{k_{eff}/m_{eff}}$", transform=ax.transAxes, fontsize=13)
    ax.grid(alpha=0.18)
    ax = axes[1]
    ax.axis("off")
    ax.text(0.04, 0.82, r"$m_1\Delta v_1+m_2\Delta v_2=0$", fontsize=18, transform=ax.transAxes)
    ax.text(0.04, 0.64, r"$(m_1,m_2,J)\rightarrow(\lambda m_1,\lambda m_2,\lambda J)$", fontsize=17, transform=ax.transAxes)
    ax.text(0.04, 0.47, r"$\Delta v_1,\Delta v_2$ remain unchanged for $\lambda>0$.", fontsize=13, transform=ax.transAxes)
    ax.text(0.04, 0.29, "A ratio may be constrained; absolute grams require an independent anchor.", fontsize=10.5, transform=ax.transAxes)
    ax.text(0.04, 0.13, "Assumes correct participants, isolated impulse, comparable motion and timing.", fontsize=10.5, color=AMBER, transform=ax.transAxes)
    save(fig, "identifiability.svg")


def tracking() -> None:
    data = json.loads((ROOT / "evidence/tracking/P27-original-feature-attribution-evaluation.json").read_text(encoding="utf-8"))
    attr = data["attrition"]
    labels = ["Visible\nreference", "Feature\nadmission", "Patch\nlinks", "Residual\nregion", "Associated\ntrack", "Eligible\ncandidate", "Final\nselected"]
    values = [attr[k] for k in ("reviewed_visible_frames", "sparse_feature_admission_frames", "patch_tracking_link_frames", "residual_region_frames", "temporally_associated_track_frames", "eligible_candidate_frames", "final_selected_track_frames")]
    retention = json.loads((ROOT / "evidence/tracking/bounded_retention_evaluation_20261025.json").read_text(encoding="utf-8"))
    assert values == [7, 7, 7, 5, 5, 3, 0]
    assert retention["recall_comparison"]["bounded_retention_recall"] == 3
    fig, axes = plt.subplots(1, 2, figsize=(13.5, 4.4), gridspec_kw={"width_ratios": [2.3, 1]})
    fig.suptitle("P27 bottle audit: feature evidence did not become a selected object", fontsize=16, weight="bold")
    ax = axes[0]
    bars = ax.bar(range(len(values)), values, color=[TEAL] * 5 + [AMBER, GRAY], width=0.7)
    ax.set(ylim=(0, 8.4), ylabel="reviewed visible frames with stage support")
    ax.set_xticks(range(len(values)), labels)
    for bar, v in zip(bars, values): ax.text(bar.get_x()+bar.get_width()/2, v+0.16, str(v), ha="center", fontsize=11)
    ax.spines[["top", "right"]].set_visible(False)
    ax = axes[1]
    ax.bar([0, 1], [0, 3], color=[GRAY, AMBER], width=0.55)
    ax.set_xticks([0, 1], ["single winner", "retain 15\neligible"])
    ax.set(ylim=(0, 7.7), ylabel="candidate overlap / 7")
    ax.text(0, 0.22, "0/7", ha="center", fontsize=11)
    ax.text(1, 3.22, "3/7", ha="center", fontsize=11)
    ax.text(0.5, 0.90, "Evaluator-only comparison;\nnot a physical track or\nproduction accuracy score.", transform=ax.transAxes, ha="center", va="top", fontsize=9.3, color=AMBER)
    ax.spines[["top", "right"]].set_visible(False)
    save(fig, "tracking_stage.svg")


def acoustics() -> None:
    app = json.loads((ROOT / "evidence/rc9/archived_app_outputs_selected.json").read_text(encoding="utf-8"))["clips"]
    ref = json.loads((ROOT / "evidence/rc9/independent_ab_pcm_rms.json").read_text(encoding="utf-8"))["clips"]
    fig, axes = plt.subplots(2, 1, figsize=(11.4, 6.3), sharex=True)
    fig.suptitle("Synthetic A/B audio timing: archived app versus independent PCM decode", fontsize=15, weight="bold")
    for ax, label in zip(axes, "AB"):
        bins = app[label]["audio_rms_timeline"]["bins"]
        app_t = [b["start_time_us"] / 1e6 for b in bins]
        app_y = [b["rms_full_scale"] for b in bins]
        ref_t = [i * 0.01 for i in range(len(ref[label]["rms_bins"]))]
        ax.plot(ref_t, ref[label]["rms_bins"], color=AMBER, lw=1.8, linestyle="--", label="Independent decoded PCM")
        ax.plot(app_t, app_y, color=TEAL, lw=1.3, label="Archived RC9 RMS bins")
        p = app[label]["audio_rms_timeline"]["maximum_bin"]
        ax.axvspan(p["start_time_us"] / 1e6, p["end_time_us"] / 1e6, facecolor=TEAL, alpha=0.24)
        ax.text(0.02, 0.82, f"{label}: {p['start_time_us']/1e6:.3f}-{p['end_time_us']/1e6:.3f} s", transform=ax.transAxes, fontsize=10, weight="bold")
        ax.set(ylabel="RMS / full scale", ylim=(0, 0.48), xlim=(1.25, 2.15))
        ax.grid(alpha=0.18)
    axes[0].legend(loc="upper right", frameon=False, fontsize=9)
    axes[1].set_xlabel("decoded audio presentation time (s)")
    fig.text(0.98, 0.01, "Peak-bin start shift B-A = +400 ms; each shaded bin is 10 ms wide. No contact claim.", ha="right", fontsize=9.2, color=GRAY)
    save(fig, "acoustic_timing.svg")


def physics() -> None:
    # The original device logs record PASS but not exact retained numerical values.
    rows = [
        ("P12 1:1", "ratio 1.0", "admitted within declared tolerance/interval", "PASS"),
        ("P12 2:1", "ratio 2.0", "admitted within declared tolerance/interval", "PASS"),
        ("P12 3:1", "ratio 3.0", "admitted within declared tolerance/interval", "PASS"),
        ("P12 three bodies", "no two-body ratio", "explicit ambiguity refusal", "PASS"),
        ("P22 rebound", "effective e = 0.5", "admitted within declared tolerance/interval", "PASS"),
        ("P22 two bodies", "no one-body wall model", "explicit ambiguity refusal", "PASS"),
    ]
    fig, ax = plt.subplots(figsize=(12.5, 4.5))
    ax.axis("off")
    ax.set_title("Constructed media fixtures: recorded device test outcomes", fontsize=16, weight="bold", loc="left", pad=20)
    table = ax.table(cellText=rows, colLabels=["Fixture", "Constructed truth", "Test assertion", "RC9 log"],
                     colWidths=[0.18, 0.20, 0.49, 0.13], cellLoc="left", loc="center")
    table.auto_set_font_size(False)
    table.set_fontsize(10)
    table.scale(1, 2.1)
    for (row, col), cell in table.get_celld().items():
        cell.set_edgecolor("#D1DCDD")
        cell.set_facecolor(NAVY if row == 0 else (LIGHT if row % 2 == 0 else "white"))
        cell.get_text().set_color("white" if row == 0 else NAVY)
        if row == 0: cell.get_text().set_weight("bold")
    fig.text(0.03, 0.01, "Logs do not retain exact output values; PASS means the assertion accepted them. Synthetic scenes, not real-world accuracy.", fontsize=9, color=AMBER)
    save(fig, "physics_fixtures.svg")


def performance() -> None:
    receipt = json.loads((ROOT / "evidence/rc9/RC9-device-validation.json").read_text(encoding="utf-8-sig"))
    old = receipt["rc8LatencyBaselineSeconds"]
    new = receipt["latencySeconds"]
    labels = list("ABCD")
    fig, ax = plt.subplots(figsize=(9.5, 4.8))
    x = list(range(4))
    ax.bar([v - 0.18 for v in x], [old[k] for k in labels], 0.35, color=GRAY, label="RC8")
    ax.bar([v + 0.18 for v in x], [new[k] for k in labels], 0.35, color=TEAL, label="RC9")
    ax.set_xticks(x, [f"Synthetic {k}" for k in labels])
    ax.set(ylabel="Analyze elapsed time (s)", ylim=(0, 82), title="Nokia C300 Analyze time: one run per clip")
    for i, k in enumerate(labels):
        ax.text(i - 0.18, old[k] + 1.5, f"{old[k]:.2f}", ha="center", fontsize=9)
        ax.text(i + 0.18, new[k] + 1.5, f"{new[k]:.2f}", ha="center", fontsize=9)
    ax.legend(frameon=False)
    ax.spines[["top", "right"]].set_visible(False)
    fig.text(0.99, 0.01, "A/B/C average: 61.19 -> 50.64 s (-17.2%). D regressed by 9.29 s. Single runs, not a statistical benchmark.", ha="right", fontsize=9, color=AMBER)
    save(fig, "performance.svg")


def timeline() -> None:
    events = [
        ("2026-10-25", "P26/P27 bottle stage audits", "0/7 selected hits"),
        ("2026-11-21", "earliest retained Git root", "P30 checkpoint"),
        ("2026-12-13", "dark-scene source correction", "0e94a64"),
        ("2026-12-18", "RC8 bounded audio timeline", "8de5905"),
        ("2026-12-18", "RC9 direct luma sampling", "a453352"),
    ]
    fig, ax = plt.subplots(figsize=(10.5, 4.5))
    ax.axis("off")
    ax.set(xlim=(0, 10), ylim=(0, 6))
    ax.text(0, 5.65, "Retained development milestones", fontsize=16, weight="bold")
    ax.plot([1.7, 1.7], [0.7, 5.0], color=TEAL, lw=2)
    for i, (date, title, detail) in enumerate(events):
        y = 4.9 - 0.93 * i
        ax.scatter([1.7], [y], color=AMBER, s=65, zorder=3)
        ax.text(0.02, y, date, va="center", fontsize=10, color=GRAY)
        ax.text(2.07, y + 0.12, title, va="center", fontsize=11, weight="bold")
        ax.text(2.07, y - 0.22, detail, va="center", fontsize=9.6, color=GRAY)
    ax.text(0, 0.22, "Dates come from original audit folders or Git commit metadata; earlier development is not represented as invented commits.", fontsize=9, color=AMBER)
    save(fig, "development_timeline.svg")


if __name__ == "__main__":
    architecture()
    identifiability()
    tracking()
    acoustics()
    physics()
    performance()
    timeline()
    print("Rendered seven evidence figures in visuals/.")
