**Title:** [1.21.1][NeoForge/Fabric] Pebble Post: signed, claim-once transfers of Pokémon between Pixelmon and Cobblemon servers

**Flair:** Mod release (or whatever the subreddit's release flair is)

**Image:** `docs/images/hero.png`

---

Pebble Post is a server-side mod that moves Pokémon between servers, including between **Pixelmon** (NeoForge) and **Cobblemon** (NeoForge or Fabric). One merged jar covers all three setups.

The interesting parts, for the modding crowd:

- **A neutral, versioned JSON format** for one Pokémon: species, form, stats, moves, item and so on.
  - It also carries the source mod's own save data, so a same-mod transfer is exact.
  - Every field that can't map is listed in an `unmapped` array and in a report the player sees. Nothing is guessed silently.
- **Crash-safe sends.** In order:
  1. The parcel is written to a temporary file and fsynced.
  2. The Pokémon is removed and storage is saved.
  3. The file is renamed.

  On start-up, a leftover temporary file becomes a parcel only if its Pokémon really left.
- **Ed25519-signed parcels.** Each server signs with its own key. Imports are off by default, and only keys on the trust list are accepted.
- **Claim-once ledger.** It is an append-only JSONL file under a file lock. The claim is forced to disk before anything is handed over, and the ledger can be shared between servers.
- **Migration.** Every player's party and PC is exported with its slots. On the new server it is claimed automatically at login, or by command for offline players.
- **One jar for NeoForge and Fabric.** The Fabric half is relocated and Forge Config API Port is bundled. Players need nothing installed.

MPL-2.0, with build steps in the README: https://github.com/WhosThatDeveloper/PebblePost

Modrinth: https://modrinth.com/mod/pebblepost

It's an unofficial addon, not affiliated with Pixelmon, Cobblemon, Nintendo, Game Freak or The Pokémon Company.
