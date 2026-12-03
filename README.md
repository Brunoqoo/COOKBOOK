# Kochbuch

Eigene Android-App zum Sammeln und Organisieren von Kochrezepten.

## Funktionen

- **Kategorien**: Salat, Hauptgericht, Süßes, Soßen – frei erweiterbar, umbenennbar, sortierbar
- **Import per Link**: Chefkoch und alle Seiten mit schema.org-Rezeptdaten; im Browser einfach *Teilen → Kochbuch*
- **Foto-Scan**: Texterkennung auf dem Handy (offline, kostenlos) oder optional per Claude-KI (eigener API-Schlüssel)
- **Portionen umrechnen**: Mengen werden automatisch skaliert, auch bei gescannten Rezepten
- **Bring!**: offizieller Bring-Import für Web-Rezepte, Zutatenliste teilen für alle anderen
- **Kochmodus**: Display bleibt an; im Querformat links Zutaten, rechts Zubereitung
- **Sicherung**: Export/Import als ZIP (recipes.json im schema.org-Format + Fotos)

## Installation über Obtainium

1. [F-Droid](https://f-droid.org) installieren, darin **Obtainium** installieren
2. In Obtainium *App hinzufügen* → `https://github.com/Brunoqoo/cookbook`
3. Obtainium installiert die neueste Version und meldet Updates

## Neue Version veröffentlichen

Ein Tag `vX.Y.Z` auf `main` startet die GitHub Action, die die signierte APK baut und als Release veröffentlicht.

Benötigte Repository-Secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
