# Änderungsprotokoll

Format angelehnt an [Keep a Changelog](https://keepachangelog.com/de/1.1.0/).

## [0.7.0-beta] – 2026-11-30

### Hinzugefügt
- Eigene Rezepte: Stammlösung pro Salz in g/L direkt in der Düngerliste einstellbar; das Ergebnis zeigt die Menge Stammlösung pro Tank und pro Liter, die Mischanleitung nennt die ml Stammlösung, die Löslichkeit wird direkt am Feld geprüft
- Wasserprofil übernehmen: Trinkwasser Freiburg, Versorgungsbereich 1 (badenova-Analyse vom 02.09.2025) mit einem Tipp eintragen
- Kalium als Wasserwert

### Behoben
- Lange Düngernamen im Herstellerschema stoßen nicht mehr an die Mengenangabe

## [0.6.0-beta] – 2026-11-30

### Hinzugefügt
- Eigene Rezepte als zweites Blatt im Nährstoffrechner: Zielwerte in mg/L (genau, höchstens, mindestens), Wasserprofil und vorhandene Dünger eingeben – die App berechnet die Dosierung je Liter und Tank, aufgeteilt auf Tank A (Calcium) und Tank B (Sulfat/Phosphat)
- EC-Prognose, die sich an gemessenen EC-Werten kalibriert, Ionenbilanz, Kennzahlen (N:K, Ca:Mg, K:Ca:Mg), Mischanleitung, Warnungen zu Ausfällung und Löslichkeit, gespeicherte Rezepte
- Düngerbibliothek: Haifa Cal GG, Haifa MKP, Hakaphos Grün und Rot, Bittersalz, Kaliumsulfat, Ca-EDTA, Green House Feeding Grow/Hybrids/Booster PK+, CANNA Mono Trace, Phosphorsäure; eigene Dünger anlegen, Oxid oder Element pro Feld wählbar
- Nicht deklarierter Schwefel wird über die Ladungsbilanz als Sulfat geschätzt und gekennzeichnet; Etiketten mit deklariertem Schwefel werden auf Plausibilität geprüft
- Phosphorsäure über die Konzentration (P-Gehalt und Dichte automatisch), neutralisiert das Hydrogencarbonat des Wassers und kommt zuletzt in den Tank
- Herstellerschema: Schwefel und Spurenelemente (Fe, Mn, Zn, Cu, B, Mo) werden berechnet; CANNA Mono Trace mit Dosis in ml/L

### Geändert
- Green House Feeding: GHF Calcium (enthält Natrium) durch Haifa Cal GG (Calciumnitrat) mit gleicher Calcium-Menge ersetzt
- Green House Feeding Grow, Hybrids und Booster PK+ mit den Werten von den Etiketten (Grow 21-5-10 + 2 MgO)

## [0.5.0-beta] – 2026-11-01

### Hinzugefügt
- Englische Oberfläche: Die App erscheint auf Englisch, wenn die Gerätesprache nicht Deutsch ist; auf deutschen Geräten bleibt alles auf Deutsch
- Sprache pro App wählbar (Android 13+: Einstellungen → Apps → GrowCalc → Sprache)

### Geändert
- Zahlen (Dezimal- und Tausendertrennzeichen) richten sich nach der Sprache, z. B. „1.47 L“ bzw. „1,47 L“
- Dünger-Wochen, Herstellerhinweise und „Bittersalz“ sind jetzt übersetzbar

## [0.4.0-beta] – 2026-11-01

### Hinzugefügt
- Bewässerungsrechner: Menge pro Topf aus Tropfer-Durchfluss (Farbcode-Presets 1,1–8,0 L/h oder eigener Wert), Tropfern pro Topf und Laufzeit
- Mehrere Bewässerungen pro Tag mit Uhrzeit und Laufzeit in Sekunden oder Minuten, Tagesmenge für alle Töpfe und Tank-Reichweite
- Umkehrmodus: Laufzeit für eine Zielmenge berechnen und als Bewässerung übernehmen
- Durchfluss auslitern mit dem Messbecher sowie gespeicherte Setups; die letzten Eingaben bleiben erhalten

## [0.3.0-beta] – 2026-11-01

### Geändert
- PPFD-Rechner neu gestaltet als Messgerät: großer Live-Wert, Lichtquelle per Wischen oder Antippen, runder Halten/Messen-Button, Erklärung im Info-Dialog
- Messung startet beim Öffnen automatisch; niedrige Werte mit einer Nachkommastelle

### Entfernt
- Manuelle Eingabe, Richtungstausch PPFD → Lux und Tabelle der typischen Umrechnungen

## [0.2.0-beta] – 2026-11-01

### Hinzugefügt
- PPFD-Rechner: Umrechnung Lux ↔ PPFD (µmol/m²/s) für Sonne/Tageslicht, LED Vollspektrum, HPS und Leuchtstofflampe
- Live-Messung mit dem Lichtsensor des Handys: geglätteter Messwert, „Wert halten“, Warnung bei übersteuertem Sensor
- Tabelle mit typischen Umrechnungen und Erklärung zu Lux, PPFD und Messgenauigkeit
- Einstellungen mit Kalibrierfaktor für den Lichtsensor

## [0.1.0-beta] – 2026-11-01

Erste öffentliche Beta.

### Hinzugefügt
- Volumenstromrechner (Luft)
- VPD-Rechner mit Bewertung
- DLI-Rechner mit Stunden-Schnellwahl
- Dosierrechner mit Schemata von Green House Feeding, Athena und Advanced Nutrients sowie Ca:Mg-Korrektur
- Neues Material-3-Design: eigenes Farbschema, Dark Mode, eigene Icons, Dashboard mit Kacheln, farbcodierte Ergebnisse
- Projektdokumentation (README, Formeln, Architektur)
- Signierte Release-APK als Download auf GitHub

### Geändert
- Paketname / Application-ID: `io.github.thedude1996.growcalc` (vorher `com.example.volumenstromrechner`)
- Theme heißt jetzt `Theme.GrowCalc`, Gradle-Projekt `GrowCalc`
