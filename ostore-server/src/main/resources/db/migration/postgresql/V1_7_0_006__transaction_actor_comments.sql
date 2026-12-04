COMMENT ON COLUMN OST_TRANSACTION.OPENED_BY_SUB IS 'Sujet du jeton de qui a ouvert la transaction (ADR-0008 §5) ; vide sécurité coupée.';
COMMENT ON COLUMN OST_TRANSACTION.OPENED_BY_NAME IS 'Nom lisible de qui a ouvert la transaction, au moment de l''ouverture (preferred_username, sinon le sujet).';
COMMENT ON COLUMN OST_TRANSACTION.CLOSED_BY_SUB IS 'Sujet du jeton de qui a validé ou annulé la transaction ; vide tant qu''elle est ouverte, si elle a expiré ou sécurité coupée.';
COMMENT ON COLUMN OST_TRANSACTION.CLOSED_BY_NAME IS 'Nom lisible de qui a validé ou annulé la transaction, au moment de la clôture.';
COMMENT ON COLUMN OST_TRANSACTION.EXTENDED_BY_SUB IS 'Sujet du jeton de qui a prolongé la transaction en dernier ; vide si elle ne l''a jamais été ou sécurité coupée.';
COMMENT ON COLUMN OST_TRANSACTION.EXTENDED_BY_NAME IS 'Nom lisible de qui a prolongé la transaction en dernier, au moment de la prolongation.';
