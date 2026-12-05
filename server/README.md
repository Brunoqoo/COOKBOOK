# Kochbuch – Server zum Teilen von Rezepten (PocketBase)

Diese Dateien richten auf deinem PocketBase-Server alles ein, was die App fürs Teilen braucht.

| Datei | Was sie macht |
|---|---|
| `pb_migrations/1796450000_kochbuch_sharing.js` | Legt die Collections (Tabellen) und ihre API Rules (Zugriffsrechte) an |
| `pb_hooks/kochbuch.pb.js` | Prüft bei der Registrierung den Einladungscode und ordnet die Person ihrer Gruppe zu |

## Collections

- **share_groups** – Gruppen, z. B. „Freunde & Familie“. Mitglieder sehen nur ihre eigenen Gruppen.
- **invites** – Einladungscodes. Pro Person ein Code, nur einmal benutzbar. Nur du (Superuser) siehst sie.
- **users** – die bestehende Benutzer-Collection, erweitert um `shareGroups`. Name und Profilbild (`avatar`) gibt es dort schon.
- **shared_recipes** – die geteilten Rezepte. Sichtbar nur für Mitglieder derselben Gruppe, ändern/löschen nur durch den Besitzer.

## Einspielen

PocketBase sucht `pb_migrations` und `pb_hooks` standardmäßig **neben** dem `pb_data`-Ordner.
Alternativ gibt es die Startoptionen `--migrationsDir` und `--hooksDir`.

1. Ordner auf den Server kopieren, z. B. nach `/srv/data/pocketbase/pb_migrations` und `/srv/data/pocketbase/pb_hooks`.
2. Im Docker-Setup beide Ordner in den Container einbinden – an dieselbe Stelle, an der `pb_data` im Container liegt, z. B.:
   ```yaml
   volumes:
     - /srv/data/pocketbase/pb_data:/pb/pb_data
     - /srv/data/pocketbase/pb_migrations:/pb/pb_migrations
     - /srv/data/pocketbase/pb_hooks:/pb/pb_hooks
   ```
3. Container neu starten. Im Log steht dann, dass die Migration angewendet wurde.

## Gruppe und Einladungen anlegen (Admin UI)

1. `share_groups` → New record → Name „Freunde & Familie“.
2. `invites` → New record → `code` (z. B. `ANNA-7K2P`), `shareGroup` wählen, `note` „für Anna“.
   Für jede Person einen eigenen Code anlegen. Benutzte Codes zeigen in `usedBy`, wer sich damit angemeldet hat.

## Rechte zurücknehmen

- Person entfernen: in `users` den Datensatz löschen (ihre geteilten Rezepte verschwinden mit).
- Unbenutzten Code ungültig machen: in `invites` löschen.
