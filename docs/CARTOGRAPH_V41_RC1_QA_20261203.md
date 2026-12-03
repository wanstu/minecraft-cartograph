# V4.1 RC1 DADM warm QA (2026-12-03)

Product commit: b8cb53ad3a36fbb5404014ec3244772c14e29b2e. Baseline restored from verified visibility11 checkpoint (1f6bd8d). Product JAR SHA256 03DCEB0387315B2A887DAC0D2B7A37D0E446638D5CB5614EE8810479B2CBA6DB (EADM).

DADM environment env_d45286d6068436f8. QA-only source copy under build/v41-warm-qa/source; compiled Java 21 against matched NeoForge 21.1.265 client classpath. Full pack BenchWorld warm copy from prior warm11 run, not a byte-identical original pre-run snapshot. Intel HD 4400 hardware GL; isolated private display. Process proc_94e322e47e234fc0 exited 0. No changes to production pack.

Real map screen callbacks (not OS mouse input): settings open, scroll outside zooms, pan outside moves camera, scroll/drag inside does not move camera; PASS. QA instrumentation excluded from product source. Panel drag displacement itself still requires visual verification.

| case | visibility11 first ms | RC1 first ms | baseline exact/100% ms | RC1 exact/100% ms |
|---|---:|---:|---:|---:|
| open-local | 1017 | 1167 | 6968 | 9100 |
| remote A | 479 | 225 | 2364 | 2338 |
| zoom-out | 257 | 106 | 3987 | 1843 |
| zoom-in | 114 | 119 | 114 | 119 |
| remote B | 129 | 102 | 1851 | 3191 |
| return | 80 | 47 | 80 | 47 |
| reopen | 103 | 62 | 103 | 62 |
| rapid-pan-final | 23 | 25 | 23 | 25 |

All eight settled exact-ready, all six LOD2 oracle cases expected=drawn=262144 columns. First open and B exact completion slower: repeat under controlled starting snapshot; cannot declare full performance pass. 120-frame work p95 21.5ms, interval p95 504.8ms during loading/interaction; not proof of smoothness. Logs and eight screenshots in build/v41-warm-qa/{results.log,client.log,game/screenshots}. No continuous-frame flicker inspection yet.

Pending: full cold archive coverage, visual Chinese HUD and menus, IME, marker CRUD/restore, scaling, player center, 45-degree anchor, repeated performance comparison. No production installation until these pass.
