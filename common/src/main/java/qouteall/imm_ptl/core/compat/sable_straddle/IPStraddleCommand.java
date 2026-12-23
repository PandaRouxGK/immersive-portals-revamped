/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric port 26.4.1: adapted to the Fabric command permission API; walker/ragdoll/elevator
 * test hooks are omitted because their compatibility backends are not ported yet.
 */
package qouteall.imm_ptl.core.compat.sable_straddle;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import qouteall.imm_ptl.core.compat.IPMixinReport;
import qouteall.imm_ptl.core.compat.sable_integration.IPShipJoints;
import qouteall.imm_ptl.core.compat.sable_integration.IPShipRopeCompat;
import qouteall.imm_ptl.core.compat.sable_physics.IPPhysicsBackend;

/**
 * {@code /ip_aeronautics straddle on|off|status}, {@code /ip_aeronautics straddle debug on|off} and the test hooks
 * {@code debug rope <from> <to>}, {@code debug swivel}, {@code debug dock}, {@code debug joints},
 * {@code debug simassemble <assembler> <from>}, {@code debug assembler <pos>}, {@code debug reroot <n>} and
 * {@code debug pymdrive <scale> <ticks>} (operators only). Registered only with Sable present.
 */
public final class IPStraddleCommand {
    private IPStraddleCommand() {
    }

    public static void register(final CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("ip_aeronautics")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.literal("compat").executes(IPStraddleCommand::compat))
                .then(Commands.literal("straddle")
                        .then(Commands.literal("on").executes(context -> setEnabled(context, true)))
                        .then(Commands.literal("off").executes(context -> setEnabled(context, false)))
                        .then(Commands.literal("status").executes(IPStraddleCommand::status))
                        .then(Commands.literal("debug")
                                .then(Commands.literal("on").executes(context -> setDebug(context, true)))
                                .then(Commands.literal("off").executes(context -> setDebug(context, false)))
                                .then(Commands.literal("rope")
                                        .then(Commands.argument("from", BlockPosArgument.blockPos())
                                                .then(Commands.argument("to", BlockPosArgument.blockPos())
                                                        .executes(IPStraddleCommand::tieRope))))
                                .then(Commands.literal("swivel").executes(IPStraddleCommand::assembleSwivels))
                                .then(Commands.literal("dock").executes(IPStraddleCommand::dockConnectors))
                                .then(Commands.literal("joints").executes(IPStraddleCommand::listJoints))
                                .then(Commands.literal("simassemble")
                                        .then(Commands.argument("assembler", BlockPosArgument.blockPos())
                                                .then(Commands.argument("from", BlockPosArgument.blockPos())
                                                        .executes(IPStraddleCommand::simAssemble))))
                                .then(Commands.literal("assembler")
                                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                                .executes(IPStraddleCommand::clickAssembler)))
                                .then(Commands.literal("reroot")
                                        .then(Commands.argument("index", IntegerArgumentType.integer())
                                                .executes(IPStraddleCommand::reroot)))
                                .then(Commands.literal("pymdrive")
                                        .then(Commands.argument("scale", DoubleArgumentType.doubleArg(0.0))
                                                .then(Commands.argument("ticks", IntegerArgumentType.integer(1))
                                                        .executes(IPStraddleCommand::pymDrive)))))));
    }

    private static int compat(final CommandContext<CommandSourceStack> context) {
        for (final String line : IPMixinReport.summary()) {
            context.getSource().sendSuccess(() -> Component.literal(line), false);
        }
        return 1;
    }

    private static int setEnabled(final CommandContext<CommandSourceStack> context, final boolean on) {
        IPStraddle.setEnabled(context.getSource().getServer(), on);
        return status(context);
    }

    private static int setDebug(final CommandContext<CommandSourceStack> context, final boolean on) {
        IPStraddle.setDebugOutline(on);
        return status(context);
    }

    private static int simAssemble(final CommandContext<CommandSourceStack> context) {
        final BlockPos assembler = BlockPosArgument.getBlockPos(context, "assembler");
        final BlockPos from = BlockPosArgument.getBlockPos(context, "from");
        final String error = IPShipJoints.simAssemble(context.getSource().getLevel(), assembler, from);
        if (error != null) {
            context.getSource().sendFailure(Component.literal("Not assembled: " + error));
            return 0;
        }
        context.getSource().sendSuccess(() -> Component.literal("Assembled from " + from.toShortString()), true);
        return 1;
    }

    private static int clickAssembler(final CommandContext<CommandSourceStack> context) {
        final String result = IPShipJoints.clickAssembler(
            context.getSource().getLevel(), BlockPosArgument.getBlockPos(context, "pos"));
        context.getSource().sendSuccess(() -> Component.literal("Assembler: " + result), true);
        return 1;
    }

    private static int reroot(final CommandContext<CommandSourceStack> context) {
        final var lines = IPHeatMapDebug.reroot(
            context.getSource().getLevel(), IntegerArgumentType.getInteger(context, "index"));
        lines.forEach(line -> context.getSource().sendSuccess(() -> Component.literal(line), true));
        return lines.size();
    }

    private static int pymDrive(final CommandContext<CommandSourceStack> context) {
        final double scale = DoubleArgumentType.getDouble(context, "scale");
        final int ticks = IntegerArgumentType.getInteger(context, "ticks");
        final ServerSubLevelContainer container = SubLevelContainer.getContainer(context.getSource().getLevel());
        int count = 0;
        for (final ServerSubLevel ship : container == null ? java.util.List.<ServerSubLevel>of() : container.getAllSubLevels()) {
            final String error = qouteall.imm_ptl.core.compat.sable_integration.IPPymCompat.debugDrive(ship, scale, ticks);
            if (error != null) {
                context.getSource().sendFailure(Component.literal("Not driven: " + error));
                return count;
            }
            count++;
        }
        final int driven = count;
        context.getSource().sendSuccess(() -> Component.literal(
            "Driving " + driven + " ship(s) at scale " + scale + " for " + ticks + " ticks"), true);
        return driven;
    }

    private static int tieRope(final CommandContext<CommandSourceStack> context) {
        final BlockPos from = BlockPosArgument.getBlockPos(context, "from");
        final BlockPos to = BlockPosArgument.getBlockPos(context, "to");
        final String error = IPShipRopeCompat.tie(context.getSource().getLevel(), from, to);
        if (error != null) {
            context.getSource().sendFailure(Component.literal("No rope: " + error));
            return 0;
        }
        context.getSource().sendSuccess(() -> Component.literal("Tied " + from.toShortString() + " to " + to.toShortString()), true);
        return 1;
    }

    private static int assembleSwivels(final CommandContext<CommandSourceStack> context) {
        final int count = IPShipJoints.assembleSwivelBearings(context.getSource().getLevel());
        context.getSource().sendSuccess(() -> Component.literal("Assembling " + count + " swivel bearing(s)"), true);
        return count;
    }

    private static int dockConnectors(final CommandContext<CommandSourceStack> context) {
        final boolean done = IPShipJoints.dockConnectors(context.getSource().getLevel());
        context.getSource().sendSuccess(() -> Component.literal(done ? "Docked two connectors" : "No two connectors to dock"), true);
        return done ? 1 : 0;
    }

    private static int listJoints(final CommandContext<CommandSourceStack> context) {
        final ServerSubLevelContainer container = SubLevelContainer.getContainer(context.getSource().getLevel());
        int jointed = 0;
        if (container != null) {
            for (final ServerSubLevel ship : container.getAllSubLevels()) {
                final var partners = IPShipJoints.partners(ship);
                if (!partners.isEmpty()) {
                    jointed++;
                    final String line = "Ship " + ship.getUniqueId() + " jointed to " + partners;
                    context.getSource().sendSuccess(() -> Component.literal(line), true);
                }
                final var connected = IPShipJoints.connected(ship);
                if (!connected.isEmpty()) {
                    final String line = "Ship " + ship.getUniqueId() + " connected to " + connected;
                    context.getSource().sendSuccess(() -> Component.literal(line), true);
                }
            }
            for (final String line : IPShipJoints.describeSprings(context.getSource().getLevel())) {
                context.getSource().sendSuccess(() -> Component.literal(line), true);
            }
        }
        final int total = jointed;
        context.getSource().sendSuccess(() -> Component.literal(total + " jointed ship(s) in "
                + context.getSource().getLevel().dimension().identifier()), true);
        return total;
    }

    private static int status(final CommandContext<CommandSourceStack> context) {
        final boolean backend = IPPhysicsBackend.isOwnBackendActive();
        final String text = "Ship straddling: " + (IPStraddle.isEnabled() ? "on" : "off")
                + (backend ? "" : " (inactive: the ipa_rapier physics backend is not running, ships use the one-step crossing)")
                + ", debug outline: " + (IPStraddle.isDebugOutline() ? "on" : "off")
                + ", sessions: " + IPStraddleSessions.keys().size();
        context.getSource().sendSuccess(() -> Component.literal(text), true);
        return IPStraddle.isAvailable() ? 1 : 0;
    }
}
