/// <reference path="../pb_data/types.d.ts" />

// Kochbuch-App: Rezepte in Gruppen teilen
//
// share_groups    Gruppen (z. B. "Freunde & Familie")
// invites         Einladungscodes, je Person einer, nur einmal benutzbar (nur Superuser)
// users           + shareGroups: in welchen Gruppen jemand Mitglied ist
// shared_recipes  geteilte Rezepte (gleiches JSON-Format wie der ZIP-Export der App)

migrate((app) => {
  const users = app.findCollectionByNameOrId("users")

  // ---- Gruppen ----
  const groups = new Collection({
    type: "base",
    name: "share_groups",
    // Mitglieder sehen ihre eigenen Gruppen
    listRule: "@request.auth.shareGroups.id ?= id",
    viewRule: "@request.auth.shareGroups.id ?= id",
    createRule: null,
    updateRule: null,
    deleteRule: null,
    fields: [
      { type: "text", name: "name", required: true, max: 100 },
      { type: "autodate", name: "created", onCreate: true, onUpdate: false },
      { type: "autodate", name: "updated", onCreate: true, onUpdate: true },
    ],
  })
  app.save(groups)

  // ---- Mitgliedschaft am Benutzer ----
  users.fields.add(new RelationField({
    name: "shareGroups",
    collectionId: groups.id,
    maxSelect: 10,
    cascadeDelete: false,
  }))

  // Registrieren darf jeder – der Hook in pb_hooks prüft den Einladungscode
  users.createRule = ""
  // Mitglieder sehen die anderen Mitglieder ihrer Gruppen (Name, Profilbild)
  users.listRule = "@request.auth.id != '' && shareGroups.id ?= @request.auth.shareGroups.id"
  users.viewRule = "@request.auth.id != '' && shareGroups.id ?= @request.auth.shareGroups.id"
  // Eigenes Profil (Name, Profilbild) ändern – aber nicht die Gruppen oder die E-Mail
  users.updateRule = "id = @request.auth.id && @request.body.shareGroups:isset = false && @request.body.email:isset = false"
  // Konto löschen = austreten (geteilte Rezepte werden mit gelöscht)
  users.deleteRule = "id = @request.auth.id"
  app.save(users)

  // ---- Einladungscodes (nur Superuser, also du in der Admin UI) ----
  const invites = new Collection({
    type: "base",
    name: "invites",
    listRule: null,
    viewRule: null,
    createRule: null,
    updateRule: null,
    deleteRule: null,
    fields: [
      { type: "text", name: "code", required: true, min: 6, max: 64 },
      { type: "relation", name: "shareGroup", required: true, collectionId: groups.id, maxSelect: 1, cascadeDelete: true },
      { type: "text", name: "note", max: 200 },
      { type: "relation", name: "usedBy", collectionId: users.id, maxSelect: 1, cascadeDelete: false },
      { type: "date", name: "usedAt" },
      { type: "autodate", name: "created", onCreate: true, onUpdate: false },
    ],
    indexes: [
      "CREATE UNIQUE INDEX idx_invites_code ON invites (code)",
    ],
  })
  app.save(invites)

  // ---- Geteilte Rezepte ----
  const recipes = new Collection({
    type: "base",
    name: "shared_recipes",
    listRule: "@request.auth.id != '' && @request.auth.shareGroups.id ?= shareGroup.id",
    viewRule: "@request.auth.id != '' && @request.auth.shareGroups.id ?= shareGroup.id",
    createRule: "@request.auth.id != '' && @request.body.owner = @request.auth.id && @request.auth.shareGroups.id ?= @request.body.shareGroup",
    updateRule: "owner = @request.auth.id" +
      " && (@request.body.owner:isset = false || @request.body.owner = @request.auth.id)" +
      " && (@request.body.shareGroup:isset = false || @request.auth.shareGroups.id ?= @request.body.shareGroup)",
    deleteRule: "owner = @request.auth.id",
    fields: [
      { type: "relation", name: "owner", required: true, collectionId: users.id, maxSelect: 1, cascadeDelete: true },
      { type: "relation", name: "shareGroup", required: true, collectionId: groups.id, maxSelect: 1, cascadeDelete: true },
      // ID des Rezepts in der App des Besitzers
      { type: "text", name: "localId", required: true, max: 64 },
      { type: "text", name: "title", required: true, max: 300 },
      // Rezept im schema.org-Format (wie im ZIP-Export)
      { type: "json", name: "data", required: true, maxSize: 1000000 },
      { type: "file", name: "image", maxSelect: 1, maxSize: 5242880,
        mimeTypes: ["image/jpeg", "image/png", "image/webp"], thumbs: ["400x300"] },
      { type: "json", name: "categories", maxSize: 5000 },
      { type: "text", name: "sourceName", max: 300 },
      { type: "autodate", name: "created", onCreate: true, onUpdate: false },
      // "updated" dient als Versionsstand für den Hinweis "Neue Version"
      { type: "autodate", name: "updated", onCreate: true, onUpdate: true },
    ],
    indexes: [
      "CREATE UNIQUE INDEX idx_shared_owner_local ON shared_recipes (owner, localId)",
      "CREATE INDEX idx_shared_group ON shared_recipes (shareGroup)",
    ],
  })
  app.save(recipes)
}, (app) => {
  // Rückgängig machen
  for (const name of ["shared_recipes", "invites"]) {
    try { app.delete(app.findCollectionByNameOrId(name)) } catch (_) {}
  }
  const users = app.findCollectionByNameOrId("users")
  users.fields.removeByName("shareGroups")
  users.createRule = null
  users.listRule = "id = @request.auth.id"
  users.viewRule = "id = @request.auth.id"
  users.updateRule = "id = @request.auth.id"
  users.deleteRule = "id = @request.auth.id"
  app.save(users)
  try { app.delete(app.findCollectionByNameOrId("share_groups")) } catch (_) {}
})
