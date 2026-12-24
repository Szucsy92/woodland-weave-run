# Multiplayer (rooms, 6.0.0)

Built on OurPlace's way of sending: a WebRTC data channel from phone to phone, set up over public Nostr relays, encrypted with the room's key; no server of our own. Only the way of sending is OurPlace's; what is said is in `net/Protocol.kt` and `net/Rooms.kt` (pure Kotlin, tested), what goes on in `net/RaceNet.kt`, the link in `net/Transport.kt`, the screens in `ui/RoomsUi.kt`.
**Both phones need 6.0.0.** The friend links of 5.x no longer work; a friend saved before becomes a room with him by itself (`friendRoom`: both phones work out the same code).

## Rooms
- A room is a secret code of 20 letters; its topic and its key come from it. Its link: `weaveracer://room#<code>~<name>`. Whoever has the code is in: it should go only to those who are meant.
- **Create room** makes one and offers its link; **Join** takes a link, a code, or a whole pasted message. The room stays on each phone until it is deleted there (`SavedRoom`, with who has been seen in it).
- While the game is open on the Racer's side the phone is in all its rooms and shows who is there.

## The greeting at every connection
Each side says hello (`Hello`): name, colour, and the mark (a hash) of its picture. A new name is taken over at once. If the mark is one we do not have, the picture is asked for and comes in pieces (`Blob`, 6000 characters each); with the same mark nothing is sent. A picture is the middle of any photo, 160 x 160, at most 60 kB (`Pictures`). Taking the picture away goes over as well.

## Playing in a room
Every phone keeps saying where it stands (`Seat`, every 1.5 s), and each works out the same from it (`RoomPlay`): a lost message does no harm.
1. Whoever taps **Play** is on the course and drives about on it: no laps, no time, nothing written down (`GameMode.RIDE`, used for nothing else).
2. When another is there: **the other one chooses the course first**, not the one who began; after every race it is the next one's turn.
3. Every phone builds the course and brings it to the GPU, and says it is ready. The one who began gives the start: the moment of the go in his clock; each phone turns it into its own (`ClockSync`, the quickest of the round trips).
4. The look at the course and the countdown run on all phones together (`sim/CourseTour.kt`). Who skips the look waits on the grid.
5. After the finish: the places, the best scenes, the next course.
A phone that says nothing for 15 s is out of the round.

## The race itself: the other one live
- With every picture it draws a phone sends its orb's whole state: 66 bytes on the `st` channel (unordered, nothing sent again), on a thread of its own: place and speed in all three directions, nose, up, in the air, what is left of the boost, its lighting-up and shot, energy, where on the course's line it is, laps, finish, being held or put back.
- `RemoteTrack` (sim/Remote.kt) draws it where it is **now**, not where it was: the newest state is carried on over the time it was on its way (half the measured round trip) by its speed and its turn, over a longer gap along the course's line. A correction is glided into.
- Measured with a driven orb (RemoteTest), the median distance between the orb as drawn and where it really was: 2-3 cm on a quick link, some 20 cm at 110 ms, about 2 m when everything goes over the relays. Up to 5.9.3 it was drawn 0.1 s in the past and more, some 4-5 m behind.
- States go out and come in on the network's own threads; when a link is choked the old ones are dropped, never queued.

## A time to beat
A time trial's run (`sim/Ghost.kt`, some 4 kB) can be sent to one friend (`Dare`): he races against it as a faint orb nobody can touch. It waits on the sender's phone until the friend's is there; so does the answer (`DareResult`).

## Links and fallbacks
- Direct: WebRTC, STUN (Cloudflare, Google, Nextcloud), optional TURN from the build (secrets TURN_URLS, TURN_USERNAME, TURN_CREDENTIAL). Two channels: `pp` (ordered, reliable) and `st` (the states).
- No direct link within 8 s (often: both on mobile data): everything goes over the relays, encrypted, the states thinned to one per 400 ms; a direct link is tried again every 45 s. It can be played like that, but the other one is clearly less exact.
- Relays: `NOSTR_RELAYS` (build property / environment), by default relay.damus.io, nos.lol, relay.primal.net; event kind 29373.

## Colours
Everybody's own colour goes out in the greeting. The start list gives each orb its own (`uniqueColours`: the one who began first, a taken colour becomes the first free one), and every phone draws every orb in the colour of that list.
