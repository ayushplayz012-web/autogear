package com.example.autogear;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;

public class AutoGearClient implements ClientModInitializer {
    private static boolean openMenu;

    @Override
    public void onInitializeClient() {
        // Returning false keeps "+gear" from being sent to the server.
        ClientSendMessageEvents.ALLOW_CHAT.register(message -> {
            if (!message.trim().equalsIgnoreCase("+gear")) return true;
            openMenu = true;
            return false;
        });

        // Open on the next tick, after the chat screen has closed.
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (openMenu) {
                openMenu = false;
                mc.setScreen(new GearScreen());
            }
        });
    }
}
