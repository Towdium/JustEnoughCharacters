package me.towdium.jecharacters.ui.spi;

import java.util.Iterator;
import java.util.ServiceLoader;

/**
 * ServiceLoader-based SPI locator for the platform/version bridges.
 * Supports explicit injection for headless tests and custom bootstrap environments.
 */
public final class UiPlatformServices {

    private final UiRenderBridge renderBridge;
    private final UiFontBridge fontBridge;
    private final UiResourceBridge resourceBridge;
    private final UiScreenHost screenHost;
    private final JechConfigBridge configBridge;

    public UiPlatformServices(
            UiRenderBridge renderBridge,
            UiFontBridge fontBridge,
            UiResourceBridge resourceBridge,
            UiScreenHost screenHost,
            JechConfigBridge configBridge
    ) {
        this.renderBridge = renderBridge;
        this.fontBridge = fontBridge;
        this.resourceBridge = resourceBridge;
        this.screenHost = screenHost;
        this.configBridge = configBridge;
    }

    public static UiPlatformServices discover(UiScreenHost screenHost) {
        return new UiPlatformServices(
                loadService(UiRenderBridge.class),
                loadService(UiFontBridge.class),
                loadService(UiResourceBridge.class),
                screenHost,
                loadService(JechConfigBridge.class)
        );
    }

    public static <T> T loadService(Class<T> serviceType) {
        Iterator<T> it = ServiceLoader.load(serviceType, serviceType.getClassLoader()).iterator();
        if (!it.hasNext()) {
            ClassLoader tccl = Thread.currentThread().getContextClassLoader();
            if (tccl != null) {
                it = ServiceLoader.load(serviceType, tccl).iterator();
            }
        }
        if (!it.hasNext()) {
            it = ServiceLoader.load(serviceType).iterator();
        }
        if (!it.hasNext()) {
            throw new IllegalStateException(
                    "No SPI provider found for " + serviceType.getName()
                            + " (missing META-INF/services/" + serviceType.getName() + ")"
            );
        }
        return it.next();
    }

    public UiRenderBridge renderBridge() {
        return renderBridge;
    }

    public UiFontBridge fontBridge() {
        return fontBridge;
    }

    public UiResourceBridge resourceBridge() {
        return resourceBridge;
    }

    public UiScreenHost screenHost() {
        return screenHost;
    }

    public JechConfigBridge configBridge() {
        return configBridge;
    }
}
