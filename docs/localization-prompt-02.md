# Textes FR/EN — états et messages du socle (Prompt 0.2)

Les clés sont stables et stockées dans les ressources Android (values/strings.xml, values-en/strings.xml). Les tableaux métier utilisent ces clés; aucune phrase affichée ne doit être construite en concaténant du texte codé en dur.

| Clé | Français | English |
|---|---|---|
| sync.pending | En attente de synchronisation | Waiting to sync |
| sync.processing | Synchronisation en cours | Syncing |
| sync.succeeded | Synchronisé | Synced |
| sync.retry | Nouvelle tentative programmée | Retry scheduled |
| sync.conflict | Conflit à examiner | Conflict needs review |
| sync.dead_letter | Échec définitif — assistance requise | Permanent failure — support required |
| sync.operation_insert | Création en attente | Creation pending |
| sync.operation_update | Modification en attente | Update pending |
| sync.operation_delete | Suppression en attente | Deletion pending |
| sync.operation_correction | Correction en attente | Correction pending |
| subscription.pending | Abonnement en attente | Subscription pending |
| subscription.trialing | Période d'essai en cours | Trial in progress |
| subscription.active | Abonnement actif | Subscription active |
| subscription.past_due | Paiement en retard | Payment overdue |
| subscription.expired | Abonnement expiré | Subscription expired |
| subscription.cancelled | Abonnement annulé | Subscription cancelled |
| subscription.suspended | Abonnement suspendu | Subscription suspended |
| payment.pending | Paiement en attente de rapprochement | Payment awaiting matching |
| payment.matched | Paiement rapproché | Payment matched |
| payment.rejected | Paiement rejeté | Payment rejected |
| payment.refunded | Paiement remboursé | Payment refunded |
| notification.created | Notification créée | Notification created |
| notification.sent | Notification envoyée | Notification sent |
| notification.received | Notification reçue | Notification received |
| notification.read | Notification lue | Notification read |
| notification.action_done | Action effectuée | Action completed |
| notification.failed | Échec de notification | Notification failed |
| support.open | Demande ouverte | Ticket open |
| support.in_progress | Demande en cours | Ticket in progress |
| support.waiting_user | En attente de votre réponse | Waiting for your reply |
| support.resolved | Demande résolue | Ticket resolved |
| support.closed | Demande clôturée | Ticket closed |
| support.priority.low | Faible | Low |
| support.priority.normal | Normale | Normal |
| support.priority.high | Élevée | High |
| support.priority.critical | Critique | Critical |
| backup.planned | Sauvegarde planifiée | Backup planned |
| backup.running | Sauvegarde en cours | Backup in progress |
| backup.succeeded | Sauvegarde terminée | Backup completed |
| backup.failed | Échec de la sauvegarde | Backup failed |
| backup.verified | Sauvegarde vérifiée | Backup verified |
| app_version.update_optional | Mise à jour disponible | Update available |
| app_version.update_required | Mise à jour obligatoire | Update required |
| app_version.current | Application à jour | App is up to date |
| validation.required | Ce champ est obligatoire | This field is required |
| validation.invalid_phone | Numéro de téléphone invalide | Invalid phone number |
| validation.invalid_amount | Montant invalide | Invalid amount |
| error.network_retry | Connexion indisponible. La reprise sera automatique. | Connection unavailable. Retry will happen automatically. |
| error.sync_conflict | Cette modification doit être examinée. | This change needs review. |
| error.permission_denied | Vous n'êtes pas autorisé à effectuer cette action. | You are not allowed to perform this action. |

## Règles de localisation

- Français (fr) est la langue de référence; anglais (en) est requis pour chaque clé visible avant livraison.
- Les états sont représentés avec une icône et un libellé, jamais uniquement par une couleur.
- Dates/heures/nombres/devises sont formatés par les API de locale; montants XAF en entier, sans décimales ni nombres flottants.
- Les identifiants, codes d'application, codes provider et données saisies par le client ne sont pas traduits.
- notification_preferences.locale n'accepte que fr ou en.
