**Title:** I made a server-side mod that sends Pokémon between Pixelmon and Cobblemon servers (signed, dupe-proof, open source)

**Flair:** Mod / Addon (whichever the subreddit uses)

**Images:** `docs/images/hero.png`, then `parcel-trusted.png` and `conversion-notes.png`

---

Hi all. Pebble Post is a server-side mod for **Pixelmon 9.4.2+ on NeoForge 1.21.1**. The same jar also runs on Cobblemon, on NeoForge or Fabric.

**What it's for**

- **Moving to a new server.** `/pebblepost migrate export all` packs every player's party and PC. On the new server, their Pokémon arrive in the same slots when they log in.
- **Two servers side by side.** A player posts a Pokémon from one server, and it leaves their party at once. They claim it on the other server: Pixelmon to Cobblemon, or Pixelmon to Pixelmon.
- **Pixelmon to Pixelmon is exact.** The parcel carries Pixelmon's own data, so the Pokémon arrives as it left.

**What carries across to Cobblemon:**

- species and forms (regional forms, Rotom, Vivillon patterns and so on);
- shiny, gender, nickname, level;
- IVs, EVs, hyper training, nature and mint;
- ability (hidden or not), moves and PP Ups;
- friendship, ball, OT, held item, size, Tera Type and Gigantamax factor.

**What doesn't:** eggs (Cobblemon has none, so the parcel waits for a Pixelmon server), the move reminder, and anything Pixelmon-only. Every loss is listed when you claim. Nothing is dropped silently.

**Dupe and forgery protection**, since that's the first question for any mod like this:

- The Pokémon is removed before the parcel is finished. A crash at any point leaves either the Pokémon or the parcel, never both.
- Every parcel is signed with the server's own Ed25519 key. Change one byte and it's refused.
- Imports are **off by default**. A server accepts only keys you've added to its trust list.
- A claim ledger means every parcel can be claimed once, and every migration once per player.
- There are send and receive blacklists (`mewtwo`, `#legendary`, `spec:shiny`…).
- Everything runs on the server, and every check runs again when Claim is clicked.

The menus are plain chest menus, so players don't need to install anything. MPL-2.0. Download it on Modrinth: https://modrinth.com/mod/pebblepost

Source and jar: https://github.com/WhosThatDeveloper/PebblePost

It's an unofficial fan-made addon, not affiliated with Pixelmon, Cobblemon, Nintendo, Game Freak or The Pokémon Company. Feedback and bug reports are welcome, especially about forms and palettes that don't map the way you'd expect.
