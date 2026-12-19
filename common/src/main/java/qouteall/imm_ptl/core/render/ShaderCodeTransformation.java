package qouteall.imm_ptl.core.render;

import com.mojang.logging.LogUtils;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.IPGlobal;

import java.util.List;
import java.util.Set;

public class ShaderCodeTransformation {
    private static final Logger LOGGER = LogUtils.getLogger();
    
    public static enum ShaderType {
        vs, fs
    }
    
    private static boolean matches(ShaderType me, ShaderType type) {
        return false;
    }
    
    public static class ConfigsObj {
        public List<Config> configs;
    }
    
    public static class TransformationEntry {
        public String comment;
        public String pattern;
        public String replacement;
    }
    
    public static class Config {
        public String comment;
        public ShaderType type;
        public Set<String> affectedShaders;
        public List<TransformationEntry> transformations;
        public boolean debugOutput;
    }
    
    private static List<Config> configs;
    
    public static void init() {
        // Legacy pre-26.x GLSL shader text transformation is inactive under MC 26.x Blaze3D/RenderPipeline.
        // Kept as a no-op so no SnakeYAML / Cloth Config runtime dependency is required on Forge.
        configs = null;
        if (IPGlobal.enableClippingMechanism) {
            LOGGER.info("Shader Code Transformation skipped (using native MC 26.x oblique projection)");
        }
        else {
            LOGGER.info("Shader Transformation Disabled");
        }
    }
    
    public static String transform(ShaderType type, String shaderId, String inputCode) {
        return null;
    }
    
    @Nullable
    private static Config getConfig(ShaderType type, String shaderId) {
        return null;
    }
    
    public static boolean shouldAddUniform(String shaderName) {
        if (configs == null) {
            LOGGER.info("Shader Transform Skipping {} in shouldAddUniform", shaderName);
            return false;
        }
        
        return configs.stream().anyMatch(config -> config.affectedShaders.contains(shaderName));
    }
}
