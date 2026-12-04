---
name: technical-report-writer
description: Author authoritative, industry-grade technical and engineering research reports, benchmark investigations, feasibility studies, and empirical evaluations conforming to ISO/IEC/IEEE 15289 and IEEE/ACM standards in Markdown and LaTeX.
---

# Technical Report Writer Skill

## Purpose
Guide the synthesis, structuring, empirical evaluation, and authoring of industrial-grade technical reports, engineering research investigations, benchmark evaluations, and feasibility studies. This skill enforces rigorous evidence standards, statistical validity, threat-to-validity analysis, and high-fidelity typography conforming to international standards (ISO/IEC/IEEE 15289:2019, IEEE Standards Style Manual, ACM Publication Guidelines).

---

## 1. Document Taxonomy & Standard Structure

Every industry-grade technical report must follow a standardized, modular document architecture based on ISO/IEC/IEEE 15289:

### 1.1 Document Header & Metadata
- **Report Title**: Descriptive, specific, and scoped (e.g., *Empirical Evaluation of Incremental Parsing Latency in IntelliJ Platform SDK 2025.1*).
- **Report ID**: Persistent identifier: `[TR-<SUBSYSTEM/DOMAIN>-<YEAR>-<INDEX>]` (e.g., `[TR-COMP-2026-001]`).
- **Authors & Affiliations**: Engineering team / research roles.
- **Classification / Distribution**: (e.g., *Internal Engineering*, *Public Technical Whitepaper*, *Confidential / Proprietary*).
- **Target Audience**: Systems architects, platform engineers, engineering leadership.
- **Revision History**: Semantic versioning table (`v1.0.0`, dates, authors, change descriptions).

### 1.2 Executive Summary / Abstract
- **Self-Contained Synthesis** ($\le 300$ words):
  1. *Context & Problem*: What critical architectural challenge or unknown necessitated this investigation?
  2. *Research Questions / Hypotheses*: What specific empirical or architectural questions are addressed?
  3. *Methodology*: How was data gathered or validated (telemetry, testbed harness, statistical sample)?
  4. *Key Findings*: 3–5 bullet points summarizing quantifiable outcomes with numerical backing.
  5. *Strategic Recommendation*: Clear, unambiguous engineering directive based on the findings.

### 1.3 Problem Statement & Research Questions
- **Engineering Context**: System landscape, operational boundaries, and business impact.
- **Research Questions (RQs)**: Explicitly formulated questions:
  - `RQ1` (Feasibility): Can component $X$ satisfy latency threshold $Y$ under constraint $Z$?
  - `RQ2` (Comparative Performance): Does approach $A$ yield statistically significant throughput improvements over baseline $B$?
  - `RQ3` (Failure Modes): What are the edge-case breakdown thresholds under memory saturation?
- **Hypotheses ($H_0 / H_1$)**: Measurable null and alternative hypotheses.

### 1.4 State of the Art & Related Work
- Comparative analysis of prior architectures, baseline implementations, or competing frameworks.
- Structured Comparison Table comparing feature support, asymptotic complexity, resource footprints, and license/operational constraints.
- Explicit gap identification justifying the current research or system upgrade.

### 1.5 Methodology & Experimental Setup
- **Testbed Hardware & Environment**: CPU architecture, RAM, OS kernel, runtime/JVM version, compiler flags, warmup conditions.
- **Data Collection / Benchmark Harness**: Profiler tools (e.g., JFR, Async-Profiler, JMH), sampling rate, duration.
- **Workload / Corpus Characteristics**: Dataset size, synthetically generated vs. production-replay corpus, distribution characteristics.
- **Controlled vs. Independent Variables**: Explicit isolation of confounding variables (e.g., OS page caching, GC pauses, CPU frequency scaling).
- **Statistical Treatment**: Number of warmups, benchmark iterations ($N \ge 30$), error margins, confidence interval calculations ($\text{CI}_{95\%}$).

### 1.6 Empirical Findings & In-Depth Analysis
- Structure findings logically around `RQ1`, `RQ2`, `RQ3`.
- Present findings using the **Triad Method**:
  1. **Visual / Tabular Representation**: High-density table or chart displaying metric values, variance, and sample size.
  2. **Quantitative Description**: Exact numerical differences (absolute values, percentage changes, effect sizes).
  3. **Architectural Interpretation**: Grounded causal explanation (e.g., cache locality, lock contention, allocation reduction).

### 1.7 Threats to Validity & Limitations
Mandatory critical assessment across four scientific validity dimensions:
1. **Construct Validity**: Do the chosen metrics genuinely measure the intended performance attributes?
2. **Internal Validity**: Could hidden confounding factors (e.g., background daemon activity, JIT tiering) have skewed the measurements?
3. **External Validity**: Can these benchmark findings generalize across diverse hardware, OS configurations, or file sizes?
4. **Reliability**: Can another engineer independently reproduce the exact results using the provided harness?

### 1.8 Risk Assessment & Engineering Feasibility
- Trade-off matrix: Cost vs. Complexity vs. Performance vs. Maintainability.
- Operational risks: Degradation paths, memory leak vectors, SDK deprecation lifecycles.
- Reversibility: Rollback cost and migration safety.

### 1.9 Actionable Recommendations & Implementation Roadmap
- Concrete directives prioritized by MoSCoW (Must / Should / Could / Won't) or Phase (P0 / P1 / P2).
- Clear pass/fail criteria for acceptance.
- Concrete milestones with estimated engineering complexity.

### 1.10 References & Standards
- Primary sources cited in standard IEEE format:
  `[1] J. Doe and A. Smith, "Real-Time Parsing Architectures," IEEE Trans. Softw. Eng., vol. 48, no. 4, pp. 1120–1135, Apr. 2024.`
- Technical standards: ISO/IEC/IEEE specifications, RFCs, official platform SDK documentation.

### 1.11 Appendices & Reproducibility Package
- Appendix A: Full Configuration Manifests & Environment Variables.
- Appendix B: Benchmark Scripts, JMH Harness Source Code, or Profiler Configurations.
- Appendix C: Raw Telemetry Tables & Complete Distribution Histograms.

---

## 2. Evidence-First & Epistemic Rigor Rules

### 2.1 The Cardinal Rule of Evidence
Never state an engineering claim without empirical backing, explicit benchmark telemetry, or authoritative literature citation.
- ❌ *"The new parser is significantly faster and more lightweight."*
- ✅ *"The new recursive-descent parser demonstrated a $42.3\%\pm 2.1\%$ reduction in mean parse time (from $142\text{ ms}$ to $82\text{ ms}$, $p < 0.001$, $N = 50$) and lowered allocation by $18.4\text{ MB}$ per 10k LOC."*

### 2.2 Statistical Precision Standards
- Report metrics with central tendency and dispersion: Mean $\pm$ Standard Deviation ($\mu \pm \sigma$) or Median ($p_{50}$) with Interquartile Range ($\text{IQR}$).
- High-tail latency must always be reported: $p_{90}, p_{99}$, and maximum recorded latency.
- Statistical significance: State sample size ($N$), test utilized (e.g., Welch's $t$-test, Mann-Whitney $U$), and confidence level ($\alpha = 0.05$ or $95\%\text{ CI}$).

### 2.3 Calibrated Epistemic Language
Distinguish clearly between direct observation, statistical inference, and speculative hypothesis:
- **Observed Fact**: *"Profiling traces confirmed that 68% of CPU cycles were consumed by lexical token allocation."*
- **Statistical Inference**: *"The correlation ($r = 0.89$) strongly indicates that memory pressure drives GC pause frequency in files $> 5{,}000$ lines."*
- **Engineering Hypothesis**: *"It is hypothesized that migrating to a flat primitive array for token storage will reduce L1 cache misses; empirical validation is scheduled for Phase 2."*

### 2.4 Lexical Anti-Patterns (Forbidden Phrasing)
- ❌ Subjective superlatives: *"blazing fast"*, *"revolutionary"*, *"best-in-class"*, *"seamless"*, *"ultra-efficient"*.
- ❌ Vague quantities: *"a lot of"*, *"minimal overhead"*, *"drastically reduced"*, *"almost instantly"*.
- ❌ Hand-waving assertions: *"It is obvious that..."*, *"Everyone knows that..."*, *"Clearly this is superior..."*.

---

## 3. Data Presentation & Typographic Standards

### 3.1 Publication-Grade Tables (Markdown & LaTeX)
- Tables must always feature clear column headers with units of measurement (e.g., `Latency (ms)`, `Throughput (ops/s)`, `Memory (MB)`).
- Align text to the left, and numbers to the right.
- In LaTeX, strictly use `booktabs` (`\toprule`, `\midrule`, `\bottomrule`). Never use vertical table rules (`|`).

#### Standard Comparative Benchmark Table Format:
| Configuration / Benchmark | Sample ($N$) | Mean Latency (ms) | $p_{95}$ Latency (ms) | $p_{99}$ Latency (ms) | Memory Alloc. (MB) | Speedup Factor |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| Baseline (v1.2.0) | 50 | $145.2 \pm 6.1$ | 182.4 | 224.1 | $84.2$ | $1.00\times$ |
| Candidate A (Zero-Copy) | 50 | $92.4 \pm 3.8$ | 114.2 | 138.5 | $41.8$ | $1.57\times$ |
| Candidate B (Arena Alloc) | 50 | **$81.6 \pm 2.4$** | **98.7** | **112.0** | **$32.1$** | **$1.78\times$** |

### 3.2 Diagramming & Visualizations
- Use **Mermaid** in Markdown:
  - System topologies & data flows $\to$ `flowchart LR` / `flowchart TD`
  - Protocol & sequence interactions $\to$ `sequenceDiagram`
  - Performance comparisons & distributions $\to$ `xychart-beta`
- In **LaTeX**, use native `tikz` and `pgfplots` environments for vector-rendered figures with calibrated axes, explicit tick labels, and legends.

---

## 4. LaTeX Typesetting Specification

When compiling technical reports to PDF via LaTeX, the following packages and configuration must be used:

```latex
\documentclass[11pt,a4paper]{article}
\usepackage[utf8]{inputenc}
\usepackage[margin=1in]{geometry}
\usepackage{amsmath,amssymb,amsfonts}
\usepackage{booktabs,tabularx,multirow}
\usepackage{microtype}
\usepackage{xcolor}
\usepackage{listings}
\usepackage{tikz,pgfplots}
\usepackage{fancyhdr}
\usepackage[colorlinks=true,linkcolor=blue!70!black,citecolor=teal!70!black,urlcolor=blue!60!black]{hyperref}

% Page Header/Footer
\pagestyle{fancy}
\fancyhf{}
\lhead{\footnotesize \textsf{\leftmark}}
\rhead{\footnotesize \textsf{Report ID: [TR-COMP-2026-001]}}
\cfoot{\thepage}
```

---

## 5. Report Authoring Workflow

When tasked with producing a technical or engineering research report:
1. **Scope & Research Question Formulation**: Define document metadata, target audience, and precise research questions (`RQ1`..`RQn`).
2. **Telemetry & Benchmark Aggregation**: Collect empirical data, profile traces, and benchmark statistics. Compute confidence intervals and variance.
3. **Comparative Analysis & Causal Attribution**: Build comparative tables. Correlate metrics with underlying architectural mechanics.
4. **Validity & Limitation Audit**: Critically dissect experimental conditions to document threats to construct, internal, external, and conclusion validity.
5. **Recommendations & Roadmap Formulation**: Synthesize quantitative findings into prioritized, actionable engineering directives.
6. **Executive Summary Synthesis**: Write the Executive Summary last to capture the full scope and core quantitative conclusions.
7. **Quality Audit**: Review against the *Evidence-First Checklist* (Section 2) to eliminate vague adjectives and ungrounded statements.
