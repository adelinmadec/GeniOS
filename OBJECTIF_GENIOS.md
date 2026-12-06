# Objectif permanent du projet GeniOS

> **Instruction prioritaire pour toute personne ou tout assistant qui reprend ce dépôt, même dans une nouvelle conversation : lire ce document avant de modifier le projet.**

## Objectif final — obligatoire

Faire de **GeniOS un véritable système d'exploitation live x86_64 qui démarre directement sur son bureau graphique GeniOS Nebula**, visible, utilisable et stable.

Le résultat attendu n'est PAS simplement :
- une compilation ISO réussie ;
- un noyau qui démarre ;
- un message disant que Java ou Xorg a été lancé ;
- un écran noir, un terminal ou un menu console.

Le résultat attendu est un **bureau graphique réellement affiché à l'écran**, avec son interface GeniOS, ses fenêtres et ses commandes, sans retomber sur le terminal ni rester bloqué sur un écran noir.

## Règle de travail absolue

**Ne pas s'arrêter à la première compilation réussie et ne pas déclarer le projet terminé tant que le démarrage graphique réel n'est pas vérifié.**

À chaque reprise du projet :

1. Lire ce document et examiner l'état réel du dépôt, de la branche et des derniers commits.
2. Vérifier les dernières exécutions GitHub Actions et consulter les journaux de l'étape qui a échoué.
3. Identifier les causes réelles des erreurs, puis corriger les fichiers concernés dans le dépôt.
4. Vérifier les scripts, dépendances, chemins, permissions, pilotes, modules noyau et ordre de démarrage affectés par les changements.
5. Relancer la compilation et les tests après les corrections.
6. Si un test échoue, lire son journal, corriger la cause et recommencer. Ne pas masquer une erreur, supprimer un test utile ou transformer un échec en succès artificiel.
7. Continuer cette boucle de diagnostic, correction et recompilation jusqu'à obtenir les preuves du démarrage graphique.
8. À chaque compte rendu, distinguer clairement ce qui est **corrigé**, **compilé**, **testé** et **réellement validé**. Ne jamais inventer un résultat ou annoncer une réussite sans preuve dans les journaux ou un test visuel.

## Conditions de validation du démarrage graphique

Le démarrage doit être vérifié de bout en bout :

- Le noyau démarre sans kernel panic.
- L'initramfs trouve et monte correctement le système live.
- Le système racine et ses fichiers sont accessibles.
- Les pilotes graphiques nécessaires sont présents et chargés ; les périphériques DRM/framebuffer attendus sont détectés.
- Xorg démarre réellement et accepte les connexions.
- Openbox démarre et conserve la session.
- Java 21 démarre avec le mode graphique activé.
- La fenêtre principale **GeniOS Nebula** est réellement créée, affichée et reste ouverte.
- Le système ne retombe pas sur le menu console, le shell ou un écran noir.
- Le test QEMU doit utiliser un affichage graphique exploitable et, lorsque possible, produire une capture d'écran vérifiable. Un test avec `-display none`, un simple message dans le journal ou un processus qui reste vivant ne suffit pas à prouver que le bureau est visible.
- Vérifier les interactions clavier et souris ainsi que les éléments essentiels du bureau dès que le démarrage graphique est validé.

Un marqueur de journal comme « fenêtre affichée » est utile, mais ne remplace pas une capture visuelle ou une vérification graphique équivalente.

## Architecture et identité à préserver

- **GeniOS Nebula** est le bureau principal natif, actuellement construit en Java 21 Swing/AWT et lancé sur Xorg avec Openbox.
- JavaFX/FXML est pris en charge comme runtime complémentaire pour les applications natives qui en ont besoin.
- Les applications et jeux Web utilisent HTML, CSS, JavaScript, WebGL et WebAudio dans leur runtime Web dédié.
- Le format de paquet applicatif du projet est **.MDC**, avec un moteur partagé qui sélectionne le runtime selon le manifeste.
- Le bureau principal ne doit pas être remplacé par un simple menu terminal ni dépendre de l'ancienne interface Web pour fonctionner.
- Préserver l'identité propre, moderne et futuriste de GeniOS Nebula.
- Maintenir autant que possible la compatibilité avec les PC modestes et les anciens matériels x86_64, en prévoyant les pilotes et solutions de rendu logiciel appropriés.
- Ne jamais formater automatiquement les disques internes ni effectuer d'opération destructive sur les données de l'utilisateur.

## Priorité des tâches

**Priorité n°1 : obtenir le démarrage graphique GeniOS Nebula fiable depuis l'ISO.**

Tant que cette priorité n'est pas validée, concentrer le travail sur les blocages de compilation, de noyau, d'initramfs, de système racine, de pilotes, de DRM/framebuffer, de Xorg, d'Openbox, de Java et de session graphique. Les améliorations secondaires ne doivent pas détourner le travail de cet objectif.

Une compilation verte est une étape, pas la fin du projet. Le projet est considéré comme ayant atteint son objectif principal uniquement lorsque GeniOS démarre et affiche réellement son bureau graphique.

## État du projet à chaque nouvelle reprise

Les numéros de runs, commits et erreurs évoluent : **ne pas considérer les anciens numéros ou anciens diagnostics comme l'état actuel**. Interroger GitHub, relire les derniers journaux et repartir de l'état présent du dépôt avant toute décision. Puis mettre à jour ce document si l'objectif ou l'architecture est explicitement modifié par le propriétaire du projet.
