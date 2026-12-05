/// <reference path="../pb_data/types.d.ts" />

// Registrierung nur mit gültigem, noch unbenutztem Einladungscode.
// Die App schickt den Code als zusätzliches Feld "inviteCode" mit.
onRecordCreateRequest((e) => {
  // Du selbst darfst in der Admin UI Benutzer ohne Code anlegen
  if (e.hasSuperuserAuth()) {
    return e.next()
  }

  const body = e.requestInfo().body || {}
  const code = String(body["inviteCode"] || "").trim()
  if (code === "") {
    throw new BadRequestError("Einladungscode fehlt")
  }

  let invite
  try {
    invite = $app.findFirstRecordByFilter("invites", "code = {:code} && usedBy = ''", { "code": code })
  } catch (_) {
    throw new BadRequestError("Einladungscode ist ungültig oder wurde schon benutzt")
  }

  // Gruppe kommt aus der Einladung – was der Client mitschickt, zählt nicht
  e.record.set("shareGroups", [invite.getString("shareGroup")])

  e.next()

  // Code als benutzt markieren
  invite.set("usedBy", e.record.id)
  invite.set("usedAt", new Date().toISOString())
  $app.save(invite)
}, "users")
