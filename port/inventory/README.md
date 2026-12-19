# Inventaire M0 — IPR vers Fabric 26.4.1

Commit IPR figé : `86525c5d7cf40fb8227ef46641639defd8f02743`
(branche `main` d'Alex-Guha/immersive-portals-revamped, 19/12/2026,
« fix(render): stop stack floors drawing over lods and ground »).
Dépôt de travail : fork `PandaRouxGK/immersive-portals-revamped`, branche `port/26.4`.

## 1. IPR par rapport à IP 6.0.7

Tag de base dans l'historique IPR : `v6.0.7` (Immersive Portals for NeoForge).
`git log v6.0.7..86525c5d` : 185 commits.
Fichiers modifiés depuis le tag : 1079 (892 ajouts, 149 modifications,
37 suppressions, 1 renommage), +142635 / -3575 lignes.
Liste complète : `ipr-vs-ip-6.0.7-files.txt`. Total : `ipr-vs-ip-6.0.7-stat.txt`.

Attention : ce diff ne couvre que les commits après le tag. Le gros du code IPR
(Immersive Aeronautics, IPSable, intégration Sable/Create) est déjà présent
dans le tag ou avant. Le vrai volume ajouté par IPR se lit dans l'arbre complet :
1132 fichiers Java (dont 18 de test), 1451 fichiers au total.

Ajouts majeurs dans l'arbre IPR (fichiers Java) :

| Dossier | Fichiers | Rôle |
| --- | --- | --- |
| `compat/mixin_create` | 169 | mixins Create / Flywheel |
| `compat/mixin_sable` | 88 | mixins Sable (+ Pym, Veil, walkers, shields) |
| `compat/create_integration` | 65 | trains, ceintures, tuyaux, shafts, ascenseurs |
| `compat/sable_integration` | 51 | objets Sable, sièges, staff, chapeaux |
| `compat/sable_straddle` | 40 | traversée fluide (moitiés coupées au portail) |
| `compat/mixin_render_tweaks` | 37 | rendu divers |
| `compat/mixin_dh` + `dh_integration` | 29 | Distant Horizons (reporté) |
| `compat/mixin_voxy` + `voxy_integration` | 20 | Voxy (exclu) |
| `compat/ship_portals` | 12 | portails sur les bateaux |
| `compat/sable_physics` | 6 | backend `ipa_rapier`, pas de physique fusionné |
| `compat/portal_pieces` | 9 | morceaux de portail |
| `src/main/java/ipaeronautics` | 1 | `RapierExt` (JNI étendu) |
| `natives/` | 184 | crate `ipa_rapier` (Sable 2.0.6 + IPSable + moteur Rapier) |

## 2. Notre IP 26.4.1 par rapport à IPR

Notre base (`mods/immersive-portals`, 26.4.0-beta.2 mc26.4.1) :
530 fichiers Java (530 dans `common` + `fabric` + tests), lignée TIGXR
(Immersive Portals Continued), portée 26.x puis 26.4.1 Fabric.
IPR : 1132 fichiers Java, lignée IP 6.0.7 NeoForge 1.21.1.

- 415 chemins relatifs identiques (même nom de fichier) ;
- 717 fichiers Java présents seulement dans IPR ;
- 115 présents seulement chez nous.
- Listes : `ipr-java-files.txt`, `our-ip-java-files.txt`.

Lecture : le cœur IP est proche (mêmes paquets), mais plusieurs centaines de
fichiers IPR sont neufs ou réécrits, et notre port Fabric a sa propre couche
plateforme (`FabricIPPlatform`, `IPPlatform`), du réseau Fabric et des mixins
26.4.1. Les ajouts IPR se greffent donc sur notre base par module.

## 3. Divergences de plateforme à traiter

- Loader : NeoForge (`@Mod`, `IEventBus`, `RegisterEvent`, `ModList`,
  `ModConfigSpec`, access transformer) contre Fabric (`ModInitializer`,
  `fabric.mod.json`, API Fabric, access widener).
- Versions : Minecraft 1.21.1 → 26.4.1, JDK 21 → 25, Sodium 0.8.13 → 0.9.4,
  Iris 1.8.14 → 1.12.3, Sable 2.0.6 NeoForge → 2.0.6 Fabric, Create 6.0.x
  1.21.1 → 6.0.10 Fabric, Aeronautics 1.3.3 → Simulated 1.3.2 Fabric.
- Notre Sable Fabric est le Sable d'origine (sans « charts »). Les natifs
  `ipa_rapier` sont à compiler depuis IPR et à injecter, pas à fusionner.

## 4. Outils

- `port/tools/mixincheck.py` : vérifie cibles de classes, méthodes et champs
  des mixins sur une liste de jars (repris d'IPR, licence Apache-2.0).
- `port/tools/check_mixins.sh` : lanceur qui prend le classpath et les configs
  `*.mixins.json` du projet.

## 5. Base de build

Branche `port/26.4` : arborescence de notre IP 26.4.1 Fabric
(`common`, `fabric`, `dimlib-common`, `dimlib-fabric`), Gradle Loom 1.19.7,
JDK 25, Fabric API 0.170.0+26.4.1, Loader 0.20.1.
LICENSE (PolyForm Shield), LICENSE-APACHE, NOTICE, LICENSING.md gardés.
