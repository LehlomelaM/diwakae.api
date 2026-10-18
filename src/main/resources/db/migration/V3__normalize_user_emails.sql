-- Case-insensitive login (diwakae-auth): normalize existing emails for lower(trim(email)) lookups.
UPDATE users SET email = lower(trim(email)) WHERE email <> lower(trim(email));
