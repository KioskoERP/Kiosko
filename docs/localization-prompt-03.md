# Textes FR/EN — Sécurité et récupération d'abonnement (Prompt 0.3)

Les clés suivantes sont disponibles dans les ressources Android du module partagé.

| Clé | Français | English |
|---|---|---|
| payment_acknowledgement_action | J'ai payé | I have paid |
| payment_acknowledgement_submitted | Votre déclaration de paiement a été envoyée pour vérification. | Your payment acknowledgement has been sent for review. |
| payment_acknowledgement_pending | Votre déclaration est déjà en cours de vérification. | Your acknowledgement is already being reviewed. |
| payment_acknowledgement_not_confirmation | Cette déclaration ne confirme pas le paiement. | This acknowledgement does not confirm the payment. |
| subscription_grace_notice | Votre accès reste disponible pendant le délai de tolérance. | Your access remains available during the grace period. |
| subscription_expired_payment_only | Votre abonnement est échu. Accédez à l'écran de paiement pour régulariser. | Your subscription has expired. Open the payment screen to restore access. |

## Contrat d'interface

- Le bouton « J'ai payé » appelle le RPC `acknowledge_payment(subscription_id)`.
- Le message de réussite confirme uniquement l'enregistrement de la déclaration, jamais la réception ou la validation d'un paiement.
- L'interface ne demande pas et ne collecte pas de PIN, OTP, SMS brut ou référence sensible via ce bouton.
- Le serveur fournit le statut de déclaration; la validation du paiement reste une opération administrative/provider distincte.
- Les textes sont identiques dans les deux ressources par clé et sont vérifiés par le test de contrat FR/EN.
