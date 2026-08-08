package com.macro.mall.agent.application;

public record ActionConfirmation(long actionId, Long cartItemId, int quantity, boolean replayed) {

    public static ActionConfirmation executed(long actionId, Long cartItemId, int quantity) {
        return new ActionConfirmation(actionId, cartItemId, quantity, false);
    }

    public static ActionConfirmation executed(long actionId, Long cartItemId, int quantity,
                                               boolean replayed) {
        return new ActionConfirmation(actionId, cartItemId, quantity, replayed);
    }

    public static ActionConfirmation replayed(long actionId) {
        return new ActionConfirmation(actionId, null, 0, true);
    }
}
