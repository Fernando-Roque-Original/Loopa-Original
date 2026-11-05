---
name: taste-skill
description: Design Taste Frontend rules (Leonxlnx/taste-skill) to eliminate generic AI UI slop through intentional typography, single-accent token discipline, layered surface contrast, and non-repetitive layout architecture.
---

# Taste-Skill (Design Taste Frontend)

1. **Typography Discipline**:
   - Pair an expressive editorial/structural display font (`Syne`, `Instrument Serif`) with a high-legibility geometric sans (`Plus Jakarta Sans`) and a technical monospace (`JetBrains Mono`) for metrics and logs.
   - Maintain a strict `12px` minimum font-size floor.
   - Keep hero headlines $\le 2$ lines and subtext concise.

2. **Color Calibration & Single Accent Lock**:
   - Define all surfaces and text via semantic CSS variables (`--ground`, `--surface-1`, `--surface-2`, `--surface-3`, `--border`, `--text-primary`, `--text-secondary`, `--text-muted`, `--accent`).
   - Lock **one primary accent color** across the interface. Never use generic purple-to-cyan AI gradients or low-contrast neon glow shadows.
   - Secondary and muted text must pass WCAG AA ($\ge 4.5:1$ contrast ratio).

3. **Layout Diversity & Shape Consistency**:
   - Never repeat uniform 3-card grids across sections. Combine at least 4 distinct layout structures: Single-line command header ($\le 68\text{px}$), Asymmetrical 7:5 hero split, Split workbench with 9:16 vertical studio monitor, and Technical checklist + live console split.
   - Lock a single corner-radius scale token (`--radius`) across all components.
