# Modrinth / CurseForge listing

**Name:** Pebble Post

**Summary** (Modrinth allows up to 256 characters):

> Send Pokémon between Pixelmon and Cobblemon servers, or migrate a whole server. Signed parcels, claimed once, never duplicated. Server-side.

**Environment:** server-side only. Clients don't need it; servers require it.

**Loaders:** NeoForge, Fabric

**Game version:** 1.21.1

**Dependencies:**

- Fabric API: required on Fabric.
- Cobblemon or Pixelmon: one of the two is needed. Pixelmon is NeoForge only.
- Kotlin for Forge: needed with Cobblemon on NeoForge. Cobblemon already requires it.

**Tags / categories:**

- Modrinth: `utility`, `management`, `transportation`, `game-mechanics`
- CurseForge: Server Utility, Addons, Utility & QoL

**Links:**

- Licence: MPL-2.0
- Source: https://github.com/WhosThatDeveloper/PebblePost
- Issues: https://github.com/WhosThatDeveloper/PebblePost/issues
- Modrinth project: https://modrinth.com/mod/pebblepost (slug `pebblepost`, submitted for review 2026-11-29)

**Gallery:** `hero.png` (featured), `send-pick.png`, `parcel-trusted.png`, `conversion-notes.png`, `parcel-untrusted.png`

---

## Description

![Pebble Post](https://raw.githubusercontent.com/WhosThatDeveloper/PebblePost/main/docs/images/hero.png)

**Works with: Pixelmon · Cobblemon · NeoForge · Fabric**

Pebble Post moves Pokémon from one Minecraft server to another, including between **Pixelmon** and **Cobblemon**.

- **Send.** A player picks a Pokémon from their party or PC. It leaves at once, as a parcel signed by the server. They claim it on the other server from a chest menu.
- **Migrate.** An admin exports every player's party and PC in one command. On the new server, each player's Pokémon are claimed into the same slots when they log in.
- **Honest conversion.** These fields map between the two mods:
  - species, forms, shiny, gender, nickname, level;
  - IVs, EVs, nature, ability, moves;
  - friendship, ball, OT, held item, size, Tera Type, Gigantamax factor.

  Anything that changed or couldn't come across is listed when the player claims. Same-mod transfers are exact.

### Can't be duped, can't be forged

- The Pokémon leaves the source before the parcel is finished. Crash-safe.
- Every parcel is signed with the server's own Ed25519 key. Imports are **off by default** and accept only keys you trust.
- A claim ledger means each parcel, and each migration, can be claimed only once. The ledger can be shared across a network.
- There are send and receive blacklists (`mewtwo`, `#legendary`, `spec:shiny`…).
- Every check runs on the server, and again at the moment of the claim.

### Requirements

| Loader | Works with | Also needs |
|---|---|---|
| NeoForge 21.1 | Pixelmon 9.4.2+, or Cobblemon 1.8+ | Kotlin for Forge, with Cobblemon |
| Fabric | Cobblemon 1.8+ | Fabric API |

Only the server needs it. The menus are ordinary chest menus.

Setup, commands, config and the file format are in the [README](https://github.com/WhosThatDeveloper/PebblePost#readme).

*Pebble Post is an unofficial fan-made addon. It is not made by, affiliated with, or endorsed by the Pixelmon team, the Cobblemon team, Nintendo, Game Freak or The Pokémon Company.*
