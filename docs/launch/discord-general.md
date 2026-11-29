**Pebble Post: send Pokémon between Pixelmon and Cobblemon servers** 📮

A server-side mod for Minecraft 1.21.1. One jar works on NeoForge (Pixelmon or Cobblemon) and on Fabric (Cobblemon).

**What it does**
• Players post a Pokémon from one server and claim it on another: Pixelmon to Cobblemon, Cobblemon to Pixelmon, or the same mod on both ends.
• Admins can migrate a whole server, with every player's party and PC. Each Pokémon goes back into its own slot when the player logs in.
• You get an honest report: every field that changed or couldn't carry over is listed when you claim. Nothing is dropped silently.

**Built so it can't be duped**
• A sent Pokémon leaves the source server before the parcel exists, and it is crash-safe.
• Every parcel is signed with the server's own Ed25519 key. Imports are off by default and only accept keys you trust.
• A claim ledger means every parcel, and every migration, can be claimed only once.
• Blacklists on both ends, and every check runs on the server.

Plain chest menus, so players don't need to install anything. Open source, MPL-2.0.

Modrinth: <https://modrinth.com/mod/pebblepost>
Source: <https://github.com/WhosThatDeveloper/PebblePost>

*Unofficial fan-made addon, not affiliated with Pixelmon, Cobblemon, Nintendo, Game Freak or The Pokémon Company.*
