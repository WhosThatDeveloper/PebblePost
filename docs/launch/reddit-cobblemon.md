**Title:** Pebble Post: move Cobblemon Pokémon between servers, or migrate a whole server, without dupes (Fabric + NeoForge, open source)

**Flair:** Addon / Mod (whichever the subreddit uses)

**Images:** `docs/images/hero.png`, then `parcel-trusted.png` and `send-confirm.png`

---

Pebble Post is a server-side addon for **Cobblemon 1.8+ on Minecraft 1.21.1**. One jar works on Fabric and NeoForge.

**What it does**

- **Send between servers.** A player picks a Pokémon from their party or PC, and it leaves at once as a signed parcel. They claim it on the other server from a chest menu. This works between Fabric and NeoForge too.
- **Migrate a whole server.** `/pebblepost migrate export all` exports every player's party and PC, online or offline. On the new server, everyone's Pokémon are claimed into the same slots when they log in.
- **Exact copies.** Cobblemon to Cobblemon restores the Pokémon from Cobblemon's own data, so aspects, marks and features all come through.
- **Moving over from Pixelmon?** It reads Pixelmon too. Most fields map, and every one that doesn't is listed when you claim.

**Dupe and forgery protection**

- The Pokémon leaves before the parcel is finished, and a crash can't leave both.
- Parcels are signed with the server's own Ed25519 key. Imports are off by default and only trusted keys are accepted.
- A claim ledger means each parcel, and each migration, can be claimed once. You can share one ledger file across a network.
- There are send and receive blacklists (`mewtwo`, `#legendary`, `spec:shiny`…). Every check runs on the server at claim time.

Players don't need to install anything. MPL-2.0.

Modrinth: https://modrinth.com/mod/pebblepost

Source: https://github.com/WhosThatDeveloper/PebblePost

It's an unofficial fan-made addon, not affiliated with the Cobblemon team, Nintendo, Game Freak or The Pokémon Company. Feedback is very welcome.
