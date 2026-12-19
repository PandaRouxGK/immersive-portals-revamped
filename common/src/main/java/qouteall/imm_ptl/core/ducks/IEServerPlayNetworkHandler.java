package qouteall.imm_ptl.core.ducks;

public interface IEServerPlayNetworkHandler {
    public boolean ip_hasAwaitingTeleport();

    /**
     * Drops the vanilla teleport this listener is waiting for, without moving the player.
     * <p>
     * The packet may already be on its way to the client. The teleport id is changed, so the
     * acknowledgement the client sends for it no longer matches and vanilla ignores it: no disconnect,
     * no snap back to a position that is older than the crossing.
     */
    public void ip_cancelPendingTeleport();
}
