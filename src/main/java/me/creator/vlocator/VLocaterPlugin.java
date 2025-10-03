package me.creator.vlocator;

import com.google.inject.Inject;
import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.command.CommandMeta;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.event.player.ServerConnectedEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import net.kyori.adventure.text.Component;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Plugin(
        id = "vlocater",
        name = "VLocater",
        version = "1.0.0",
        authors = {"Mine13zoom"}
)
public class VLocaterPlugin {

    private final ProxyServer server;
    private final CommandManager commandManager;
    private final Map<UUID, UUID> following = new ConcurrentHashMap<>();

    @Inject
    public VLocaterPlugin(ProxyServer server, CommandManager commandManager) {
        this.server = server;
        this.commandManager = commandManager;
    }

    @Subscribe
    public void onProxyInitialization(ProxyInitializeEvent event) {
        // Register /find
        CommandMeta findMeta = commandManager.metaBuilder("find").build();
        commandManager.register(findMeta, new SimpleCommand() {
            @Override
            public void execute(Invocation invocation) {
                if (!(invocation.source() instanceof Player player)) {
                    invocation.source().sendMessage(Component.text("Only players can use this command."));
                    return;
                }

                if (!player.hasPermission("vlocater.find")) {
                    player.sendMessage(Component.text("You do not have permission to use this command."));
                    return;
                }

                String[] args = invocation.arguments();
                if (args.length == 0) {
                    player.sendMessage(Component.text("Usage: /find <player>"));
                    return;
                }

                String targetName = args[0];
                Optional<Player> target = server.getPlayer(targetName);

                if (target.isPresent() && target.get().getCurrentServer().isPresent()) {
                    player.sendMessage(Component.text(
                            target.get().getUsername() + " is on server: " +
                                    target.get().getCurrentServer().get().getServerInfo().getName()
                    ));
                } else {
                    player.sendMessage(Component.text("Player not found or not on a server."));
                }
            }
        });

        // Register /goto
        CommandMeta gotoMeta = commandManager.metaBuilder("goto").build();
        commandManager.register(gotoMeta, new SimpleCommand() {
            @Override
            public void execute(Invocation invocation) {
                if (!(invocation.source() instanceof Player player)) {
                    invocation.source().sendMessage(Component.text("Only players can use this command."));
                    return;
                }

                if (!player.hasPermission("vlocater.goto")) {
                    player.sendMessage(Component.text("You do not have permission to use this command."));
                    return;
                }

                String[] args = invocation.arguments();
                if (args.length == 0) {
                    player.sendMessage(Component.text("Usage: /goto <player>"));
                    return;
                }

                String targetName = args[0];
                Optional<Player> target = server.getPlayer(targetName);

                if (target.isPresent() && target.get().getCurrentServer().isPresent()) {
                    RegisteredServer targetServer = target.get().getCurrentServer().get().getServer();
                    player.createConnectionRequest(targetServer).fireAndForget();
                    player.sendMessage(Component.text("Connecting to " + targetName + "'s server..."));
                } else {
                    player.sendMessage(Component.text("Player not found or not on a server."));
                }
            }
        });

        // Register /follow
        CommandMeta followMeta = commandManager.metaBuilder("follow").build();
        commandManager.register(followMeta, new SimpleCommand() {
            @Override
            public void execute(Invocation invocation) {
                if (!(invocation.source() instanceof Player player)) {
                    invocation.source().sendMessage(Component.text("Only players can use this command."));
                    return;
                }

                if (!player.hasPermission("vlocater.follow")) {
                    player.sendMessage(Component.text("You do not have permission to use this command."));
                    return;
                }

                String[] args = invocation.arguments();
                if (args.length == 0) {
                    if (following.containsKey(player.getUniqueId())) {
                        following.remove(player.getUniqueId());
                        player.sendMessage(Component.text("You are no longer following anyone."));
                    } else {
                        player.sendMessage(Component.text("Usage: /follow <player>"));
                    }
                    return;
                }

                String targetName = args[0];
                Optional<Player> target = server.getPlayer(targetName);

                if (target.isEmpty()) {
                    player.sendMessage(Component.text("Player not found."));
                    return;
                }

                if (target.get().equals(player)) {
                    player.sendMessage(Component.text("You cannot follow yourself."));
                    return;
                }

                UUID followerId = player.getUniqueId();
                UUID targetId = target.get().getUniqueId();

                if (following.containsKey(followerId) && following.get(followerId).equals(targetId)) {
                    following.remove(followerId);
                    player.sendMessage(Component.text("You are no longer following " + target.get().getUsername() + "."));
                } else {
                    following.put(followerId, targetId);
                    player.sendMessage(Component.text("You are now following " + target.get().getUsername() + "."));
                    if (target.get().getCurrentServer().isPresent()) {
                        RegisteredServer targetServer = target.get().getCurrentServer().get().getServer();
                        player.createConnectionRequest(targetServer).fireAndForget();
                        player.sendMessage(Component.text("Connecting to " + target.get().getUsername() + "'s server..."));
                    }
                }
            }
        });
    }

    @Subscribe
    public void onServerConnected(ServerConnectedEvent event) {
        final Player playerWhoMoved = event.getPlayer();
        final RegisteredServer newServer = event.getServer();

        // Case 1: The player who moved is a FOLLOWER.
        // If they are, they should be moved back to the server of the person they are following.
        if (following.containsKey(playerWhoMoved.getUniqueId())) {
            UUID followedId = following.get(playerWhoMoved.getUniqueId());

            server.getPlayer(followedId).ifPresent(followedPlayer -> {

                followedPlayer.getCurrentServer().ifPresent(followedPlayerServerConnection -> {
                    RegisteredServer followedPlayerServer = followedPlayerServerConnection.getServer();

                    if (!newServer.equals(followedPlayerServer)) {
                        playerWhoMoved.createConnectionRequest(followedPlayerServer).fireAndForget();
                    } else {
                    }
                });
            });
            return; // We are done if the player who moved was a follower.
        }

        // Case 2: The player who moved is being FOLLOWED by someone else.
        // We need to find the follower and move them to the new server.
        for (Map.Entry<UUID, UUID> entry : following.entrySet()) {
            if (entry.getValue().equals(playerWhoMoved.getUniqueId())) {
                UUID followerId = entry.getKey();

                server.getPlayer(followerId).ifPresent(follower -> {
                    if (!follower.getCurrentServer().get().getServer().equals(newServer)) {
                        follower.createConnectionRequest(newServer).fireAndForget();
                        follower.sendMessage(Component.text("Following " + playerWhoMoved.getUsername() + " to " + newServer.getServerInfo().getName() + "..."));
                    } else {
                    }
                });
            }
        }
    }
}