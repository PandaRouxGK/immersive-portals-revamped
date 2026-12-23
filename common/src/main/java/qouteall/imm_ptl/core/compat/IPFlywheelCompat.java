package qouteall.imm_ptl.core.compat;

import qouteall.imm_ptl.core.platform_specific.IPPlatform;
import qouteall.q_misc_util.Helper;

public class IPFlywheelCompat {
    
    public static boolean isFlywheelPresent = false;
    
    public static void init(){
        if (IPPlatform.get().isModLoaded("flywheel")) {
            Helper.log("Flywheel is present");
        }
        
    }
    
}
