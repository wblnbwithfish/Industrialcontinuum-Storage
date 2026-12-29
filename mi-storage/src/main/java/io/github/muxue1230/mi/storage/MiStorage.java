package io.github.muxue1230.mi.storage;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.storage.condition.FrozenCondition;
import io.github.muxue1230.mi.storage.logic.PalletMaterializer;
import io.github.muxue1230.mi.storage.logic.RackLogic;
import io.github.muxue1230.mi.storage.plc.LocCommitCommand;
import io.github.muxue1230.mi.storage.plc.LocCountCommand;
import io.github.muxue1230.mi.storage.plc.LocFindCommand;
import io.github.muxue1230.mi.storage.plc.LocQueryCommand;
import io.github.muxue1230.mi.storage.plc.LocReleaseCommand;
import io.github.muxue1230.mi.storage.plc.LocReserveCommand;
import io.github.muxue1230.mi.storage.plc.LocSummaryCommand;
import io.github.muxue1230.mi.storage.plc.LocTakeCommand;
import io.github.muxue1230.mi.storage.plc.LocPutCommand;
import io.github.muxue1230.mi.storage.port.StorageInventoryProvider;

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
        // 原版散料默认登记（料仓用）
        io.github.muxue1230.mi.storage.bulk.DefaultBulkMaterials.registerDefaults();
        // 冷库 / 危险品库房间类型登记（RoomApi）
        io.github.muxue1230.mi.storage.logic.MiStorageRooms.register();
        // 工厂闭包捕获物化器：注册之后再换也不会影响已建成的结构
        PalletMaterializer materializer = palletMaterializer;
        MiApi.structures().registerLogicType(MiStorageIds.id("rack"),
                parameters -> new RackLogic(parameters, materializer, null));
        MiApi.inventory().registerProvider(10, StorageInventoryProvider.INSTANCE);
        MiApi.storage().registerCondition(new FrozenCondition());
        // LOC_* 指令族：库位查询 / 汇总 / 计数 / 定位 / 预留 / 提交 / 释放 / 写入 / 取出
        MiApi.plc().registerCommand(new LocQueryCommand());
        MiApi.plc().registerCommand(new LocSummaryCommand());
        MiApi.plc().registerCommand(new LocCountCommand());
        MiApi.plc().registerCommand(new LocFindCommand());
        MiApi.plc().registerCommand(new LocReserveCommand());
        MiApi.plc().registerCommand(new LocCommitCommand());
        MiApi.plc().registerCommand(new LocReleaseCommand());
        MiApi.plc().registerCommand(new LocPutCommand());
        MiApi.plc().registerCommand(new LocTakeCommand());
        // AGV 路线任务：PLC 向最近 AGV 下达前往地面导引标记格的路线
        MiApi.plc().registerCommand(new io.github.muxue1230.mi.storage.plc.AgvDispatchCommand());
    }
}
