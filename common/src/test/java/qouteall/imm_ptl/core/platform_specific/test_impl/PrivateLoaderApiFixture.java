package qouteall.imm_ptl.core.platform_specific.test_impl;

import java.util.List;

/**
 * Cross-package fixture whose public interfaces are implemented by package-private classes,
 * mirroring Fabric Loader's {@code ModContainerImpl} / {@code V1ModMetadata} / {@code SemanticVersionImpl}
 * and NeoForge/Forge FML's internal {@code ModFileInfo} / {@code ModInfo} implementations.
 * Calling {@code obj.getClass().getMethod(...).invoke(obj)} from {@code qouteall.imm_ptl.core.platform_specific}
 * throws {@link IllegalAccessException}; reflecting through the public interfaces succeeds.
 */
public final class PrivateLoaderApiFixture {
    private PrivateLoaderApiFixture() {}

    public interface FakeModContainer {
        FakeModMetadata getMetadata();
    }

    public interface FakeModMetadata {
        FakeVersion getVersion();
    }

    public interface FakeVersion {
        String getFriendlyString();
    }

    public interface FakeModFileInfo {
        List<FakeModInfo> getMods();
        String versionString();
    }

    public interface FakeModInfo {
        String getModId();
        Object getVersion();
    }

    public static FakeModContainer newPrivateFabricContainer(String friendlyVersion) {
        return new PrivateContainerImpl(new PrivateMetadataImpl(new PrivateVersionImpl(friendlyVersion)));
    }

    public static FakeModFileInfo newPrivateFmlModFileInfo(String modId, String version) {
        return new PrivateModFileInfoImpl(List.of(new PrivateModInfoImpl(modId, version)), "fallback-0.0.0");
    }

    static final class PrivateContainerImpl implements FakeModContainer {
        private final FakeModMetadata metadata;

        PrivateContainerImpl(FakeModMetadata metadata) {
            this.metadata = metadata;
        }

        @Override
        public FakeModMetadata getMetadata() {
            return metadata;
        }
    }

    static final class PrivateMetadataImpl implements FakeModMetadata {
        private final FakeVersion version;

        PrivateMetadataImpl(FakeVersion version) {
            this.version = version;
        }

        @Override
        public FakeVersion getVersion() {
            return version;
        }
    }

    static final class PrivateVersionImpl implements FakeVersion {
        private final String friendly;

        PrivateVersionImpl(String friendly) {
            this.friendly = friendly;
        }

        @Override
        public String getFriendlyString() {
            return friendly;
        }
    }

    static final class PrivateModFileInfoImpl implements FakeModFileInfo {
        private final List<FakeModInfo> mods;
        private final String fallback;

        PrivateModFileInfoImpl(List<FakeModInfo> mods, String fallback) {
            this.mods = mods;
            this.fallback = fallback;
        }

        @Override
        public List<FakeModInfo> getMods() {
            return mods;
        }

        @Override
        public String versionString() {
            return fallback;
        }
    }

    static final class PrivateModInfoImpl implements FakeModInfo {
        private final String modId;
        private final String version;

        PrivateModInfoImpl(String modId, String version) {
            this.modId = modId;
            this.version = version;
        }

        @Override
        public String getModId() {
            return modId;
        }

        @Override
        public Object getVersion() {
            return version;
        }
    }
}
