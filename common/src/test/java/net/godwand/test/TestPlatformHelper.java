package net.godwand.test;

import net.godwand.platform.IPlatformHelper;
import java.nio.file.Path;

public final class TestPlatformHelper implements IPlatformHelper {
    @Override public String getPlatformName() { return "Test"; }
    @Override public boolean isModLoaded(String modId) { return false; }
    @Override public boolean isDevelopmentEnvironment() { return true; }
    @Override public Path getConfigDirectory() { return Path.of("build/test-config"); }
}
