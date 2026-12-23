package qouteall.dimlib.api.event;

import net.minecraft.resources.Identifier;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * Lightweight, loader-agnostic array-backed event supporting ordered phases.
 * Drop-in replacement for Fabric's {@code Event<T>} in common multi-loader code.
 */
public final class DimLibEvent<T> {
    public static final Identifier DEFAULT_PHASE =
        Identifier.fromNamespaceAndPath("dimlib", "default");

    private final Class<? super T> type;
    private final Function<T[], T> invokerFactory;
    private final Object lock = new Object();

    private final Map<Identifier, List<T>> phaseListeners = new LinkedHashMap<>();
    private final Map<Identifier, Set<Identifier>> phaseAfter = new HashMap<>();

    private volatile T invoker;

    private DimLibEvent(Class<? super T> type, Function<T[], T> invokerFactory) {
        this.type = Objects.requireNonNull(type, "type");
        this.invokerFactory = Objects.requireNonNull(invokerFactory, "invokerFactory");
        this.phaseListeners.put(DEFAULT_PHASE, new ArrayList<>());
        updateInvoker();
    }

    public static <T> DimLibEvent<T> createArrayBacked(
        Class<? super T> type,
        Function<T[], T> invokerFactory
    ) {
        return new DimLibEvent<>(type, invokerFactory);
    }

    public T invoker() {
        return invoker;
    }

    public void register(T listener) {
        register(DEFAULT_PHASE, listener);
    }

    public void register(Identifier phase, T listener) {
        Objects.requireNonNull(phase, "phase");
        Objects.requireNonNull(listener, "listener");
        synchronized (lock) {
            phaseListeners.computeIfAbsent(phase, k -> new ArrayList<>()).add(listener);
            updateInvoker();
        }
    }

    public void addPhaseOrdering(Identifier firstPhase, Identifier secondPhase) {
        Objects.requireNonNull(firstPhase, "firstPhase");
        Objects.requireNonNull(secondPhase, "secondPhase");
        if (firstPhase.equals(secondPhase)) {
            throw new IllegalArgumentException("Tried to order phase after itself: " + firstPhase);
        }
        synchronized (lock) {
            phaseListeners.computeIfAbsent(firstPhase, k -> new ArrayList<>());
            phaseListeners.computeIfAbsent(secondPhase, k -> new ArrayList<>());
            // secondPhase runs after firstPhase
            phaseAfter.computeIfAbsent(secondPhase, k -> new HashSet<>()).add(firstPhase);
            updateInvoker();
        }
    }

    @SuppressWarnings("unchecked")
    private void updateInvoker() {
        List<Identifier> orderedPhases = sortPhases();
        List<T> flat = new ArrayList<>();
        for (Identifier phase : orderedPhases) {
            List<T> list = phaseListeners.get(phase);
            if (list != null) {
                flat.addAll(list);
            }
        }
        T[] array = (T[]) Array.newInstance(type, flat.size());
        flat.toArray(array);
        this.invoker = invokerFactory.apply(array);
    }

    private List<Identifier> sortPhases() {
        List<Identifier> allPhases = new ArrayList<>(phaseListeners.keySet());
        List<Identifier> result = new ArrayList<>(allPhases.size());
        Set<Identifier> visited = new HashSet<>();
        Set<Identifier> visiting = new HashSet<>();

        for (Identifier phase : allPhases) {
            visitPhase(phase, visited, visiting, result);
        }
        return result;
    }

    private void visitPhase(
        Identifier phase,
        Set<Identifier> visited,
        Set<Identifier> visiting,
        List<Identifier> result
    ) {
        if (visited.contains(phase)) {
            return;
        }
        if (!visiting.add(phase)) {
            // Cycle detected; break deterministically rather than crashing.
            return;
        }
        Set<Identifier> deps = phaseAfter.get(phase);
        if (deps != null) {
            for (Identifier dep : deps) {
                visitPhase(dep, visited, visiting, result);
            }
        }
        visiting.remove(phase);
        visited.add(phase);
        result.add(phase);
    }
}
