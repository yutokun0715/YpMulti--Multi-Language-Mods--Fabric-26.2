// YpMulti JavaScript API (experimental)
print("JavaScript loaded!");

function welcome(player) {
    player.sendMessage("Welcome, " + player.name + "!");
    broadcast(player.name + " joined!");
}

// Runs every time the event fires.
on("player_join", welcome);

// Runs only once, then unregisters itself.
once("server_start", function() {
    print("Server started!");
});

// To unregister a callback later:
// off("player_join", welcome);
