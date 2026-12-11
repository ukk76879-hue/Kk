# Fonts

`app/src/main/res/font/` holds the same variable fonts the installed app ships, converted
losslessly from its WOFF2 files (GRIT-AXIOM-Theme.apk `assets/public/assets/`, identical
hashes to the files the Astra bundle preloads) to TTF with fontTools:

| File | Source | Axis |
|---|---|---|
| `fraunces_italic_variable.ttf` | `fraunces-latin-wght-italic-Py8at3oI.woff2` | wght 100–900 |
| `fraunces_variable.ttf` | `fraunces-latin-wght-normal-ukD16Tqj.woff2` | wght 100–900 |
| `inter_variable.ttf` | `inter-latin-wght-normal-Dx4kXJAl.woff2` | wght 100–900 |

Fraunces (Undercase Type) and Inter (Rasmus Andersson) are licensed under the SIL Open Font
License 1.1. Only the Latin subsets are included; Latin-Extended, Cyrillic, Greek and
Vietnamese subsets are still to be added for full text parity.
