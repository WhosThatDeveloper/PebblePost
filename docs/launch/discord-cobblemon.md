**Pebble Post: move Cobblemon Pokémon between servers, safely** 📮

A server-side Cobblemon addon for 1.21.1. One jar works on **Fabric** and **NeoForge**.

**What it does**
• Players post a Pokémon from one server and claim it on another, for example from a survival server to a hub or event server, or between a Fabric and a NeoForge server.
• Admins can migrate a whole server, with every player's party and PC boxes. Everything is claimed for them in the same slots when they log in, even if they're offline when you run the import.
• Same-mod transfers restore the Pokémon exactly from Cobblemon's own data: aspects, marks, features, the lot.

**Built so it can't be duped**
• A sent Pokémon leaves the source before the parcel is finished, and it is crash-safe.
• Every parcel is signed with the server's Ed25519 key. Imports are off by default and only accept keys you trust.
• A claim ledger means each parcel, and each migration, can be claimed once. Point several servers at one ledger file for a network.
• Send and receive blacklists (`mewtwo`, `#legendary`, `spec:shiny`…), and every check runs on the server at claim time.

Plain chest menus, so nothing to install for players. Open source, MPL-2.0.

Modrinth: <https://modrinth.com/mod/pebblepost>
Source: <https://github.com/WhosThatDeveloper/PebblePost>

*Unofficial fan-made addon, not made by or affiliated with the Cobblemon team, Nintendo, Game Freak or The Pokémon Company.*
