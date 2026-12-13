package io.github.wblnn.mistorage;

import io.github.muxue1230.mi.api.MiApi;
import io.github.wblnn.mistorage.condition.FrozenCondition;
import io.github.wblnn.mistorage.logic.PalletMaterializer;
import io.github.wblnn.mistorage.logic.RackLogic;
import io.github.wblnn.mistorage.plc.LocQueryCommand;
import io.github.wblnn.mistorage.port.StorageInventoryProvider;

/**
 * MI: Storage 的公共注册入口。只依赖 mi-api 与原版类，不引用 Core 实现包。
 */
public final class MiStorage {
    private MiStorage() {}

    private static volatile PalletMaterializer palletMaterializer;

    /**
     * 注入托盘物化器。由 neoforge 模块在 {@link #init()} **之前**调用：
     * 逻辑模块不能引用 {@code PalletItem}，所以托盘身份只能由加载器侧补上。
     */
    public static void setPalletMaterializer(PalletMaterializer materializer) {
        palletMaterializer = materializer;
    }

    public static PalletMaterializer palletMaterializer() {
        return palletMaterializer;
    }

    public static void init() {
        // 工厂闭包捕获物化器：注册之后再换也不会影响已建成的结构
        PalletMaterializer materializer = palletMaterializer;
        MiApi.structures().registerLogicType(MiStorageIds.id("rack"),
                parameters -> new RackLogic(parameters, materializer, null));
        MiApi.inventory().registerProvider(10, StorageInventoryProvider.INSTANCE);
        MiApi.storage().registerCondition(new FrozenCondition());
        MiApi.plc().registerCommand(new LocQueryCommand());
    }
}
