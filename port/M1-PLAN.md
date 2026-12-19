# M1 — IPR-lite (en cours)

But : bateaux Sable visibles et traversant les portails du Nether en un saut,
sièges Create (train, bateau) qui traversent et reviennent.

Base : `common/` + `fabric/` de notre IP 26.4.1. Les ajouts IPR sont repris
depuis la branche `main` du fork (commit figé 86525c5d).

Ordre de portage :

1. Point d'entrée : appel serveur de la traversée Sable (équivalent de
   `IPShipPortalTraversal`), sur les événements serveur Fabric déjà branchés
   dans `FabricIPPlatform`.
2. `IPSableBridge` : déplacer un `ServerSubLevel` d'une dimension à l'autre
   (sérialiser, retirer, recharger dans la dimension d'arrivée, réappliquer
   position/rotation du portail). Version un saut, sans `ipa_rapier`.
3. Détection : balayage des sous-niveaux Sable contre les entités `Portal`
   d'IP (équivalent `IPShipPortalTraversalImpl.scanLevel` + `IPShipCrossingDetector`).
4. Déplacement des passagers et sièges : `IPShipRiderCarry`, sièges Create
   (`IPCreateSeatedView`, `IPCreateRiderTeleport`) pour les trains et bateaux.
5. Visibilité côté client : envoi des sous-niveaux aux joueurs qui les voient
   à travers un portail (`IPShipThroughPortalSync`, `IPSablePortalSyncClient`).
6. Mixins Sable minimum : chargement du sous-niveau, tick, rendu, pas de
   `mixin_voxy`, pas de `mixin_dh`.
7. Test en jeu : instance dédiée, port 26004, conditions lues dans les logs,
   capture F3 sans entités.

Hors M1 : natifs `ipa_rapier`, moitiés coupées au portail (M2), ceintures,
tuyaux, shafts, ascenseurs (M3), rendu Sodium/Iris dédié (M4).
