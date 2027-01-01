/// <reference path="../pb_data/types.d.ts" />

// Claude für alle Gruppenmitglieder, ohne dass jemand einen eigenen API-Key braucht.
// Der Key steht nur auf dem Server (Umgebungsvariable ANTHROPIC_API_KEY aus der .env).
// Nur angemeldete Mitglieder einer Gruppe dürfen die Route nutzen, mit Tageslimit.

// Ist Claude über den Server verfügbar?
routerAdd("GET", "/api/kochbuch/claude", (e) => {
  const key = $os.getenv("ANTHROPIC_API_KEY")
  return e.json(200, { available: !!key })
}, $apis.requireAuth("users"))

// Anfrage an Claude weiterleiten
routerAdd("POST", "/api/kochbuch/claude", (e) => {
  const DAILY_LIMIT = 150 // Anfragen pro Mitglied und Tag
  const MAX_TOKENS = 16000

  const key = $os.getenv("ANTHROPIC_API_KEY")
  if (!key) {
    return e.json(503, { error: { type: "no_key", message: "Auf dem Server ist kein Claude-Key hinterlegt." } })
  }

  const user = e.auth
  const groups = user.get("shareGroups") || []
  if (!groups.length) {
    return e.json(403, { error: { type: "no_group", message: "Nur für Mitglieder einer Gruppe." } })
  }

  // Einfaches Tageslimit pro Mitglied (zählt im Arbeitsspeicher, beginnt nach Neustart neu)
  const day = new Date().toISOString().substring(0, 10)
  const counterKey = "claude_" + user.id + "_" + day
  const used = $app.store().get(counterKey) || 0
  if (used >= DAILY_LIMIT) {
    return e.json(429, { error: { type: "daily_limit", message: "Tageslimit für Claude erreicht." } })
  }
  $app.store().set(counterKey, used + 1)

  const body = e.requestInfo().body || {}
  const model = String(body["model"] || "")
  if (!model.startsWith("claude-")) {
    return e.json(400, { error: { type: "bad_model", message: "Ungültiges Modell." } })
  }
  const request = {
    model: model,
    max_tokens: Math.min(Number(body["max_tokens"]) || 4000, MAX_TOKENS),
    messages: body["messages"] || [],
  }
  if (body["system"]) request.system = body["system"]

  const res = $http.send({
    url: "https://api.anthropic.com/v1/messages",
    method: "POST",
    headers: {
      "content-type": "application/json",
      "x-api-key": key,
      "anthropic-version": "2023-06-01",
    },
    body: JSON.stringify(request),
    timeout: 180,
  })

  return e.json(res.statusCode, res.json || { error: { type: "bad_response", message: "Keine gültige Antwort von Claude." } })
}, $apis.requireAuth("users"))
