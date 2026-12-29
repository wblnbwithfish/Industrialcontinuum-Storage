package io.github.muxue1230.mi.storage.neoforge;

import io.github.muxue1230.mi.storage.MiStorageIds;

import io.github.muxue1230.mi.storage.neoforge.menu.CrateMenu;
import io.github.muxue1230.mi.storage.neoforge.menu.RackMenu;
import io.github.muxue1230.mi.storage.neoforge.menu.SorterMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** 菜单类型注册。 */
public final class MiStorageMenus {
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, MiStorageIds.MOD_ID);

    public static final DeferredHolder<MenuType<?>, MenuType<CrateMenu>> CRATE =
            MENUS.<MenuType<CrateMenu>>register("industrial_crate",
                    () -> IMenuTypeExtension.create((id, inv, buf) -> new CrateMenu(id, inv, buf)));

    /** 货架 GUI：插入槽 + 占用分页网格（见 RackMenu 的类注释）。 */
    public static final DeferredHolder<MenuType<?>, MenuType<RackMenu>> RACK =
            MENUS.<MenuType<RackMenu>>register("rack",
                    () -> IMenuTypeExtension.create((id, inv, buf) -> new RackMenu(id, inv, buf)));

    /** 分拣器规则界面（S1-2b）。 */
    public static final DeferredHolder<MenuType<?>, MenuType<SorterMenu>> SORTER =
            MENUS.<MenuType<SorterMenu>>register("sorter",
                    () -> IMenuTypeExtension.create((id, inv, buf) -> new SorterMenu(id, inv, buf)));

    /** 冷库目标温度界面（S3）。 */
    public static final DeferredHolder<MenuType<?>, MenuType<io.github.muxue1230.mi.storage.neoforge.menu.ColdRoomMenu>> COLD_ROOM =
            MENUS.<MenuType<io.github.muxue1230.mi.storage.neoforge.menu.ColdRoomMenu>>register("cold_room",
                    () -> IMenuTypeExtension.create((id, inv, buf) ->
                            new io.github.muxue1230.mi.storage.neoforge.menu.ColdRoomMenu(id, inv, buf)));

    /** 危险品库分类界面（S3）。 */
    public static final DeferredHolder<MenuType<?>, MenuType<io.github.muxue1230.mi.storage.neoforge.menu.HazardStoreMenu>> HAZARD_STORE =
            MENUS.<MenuType<io.github.muxue1230.mi.storage.neoforge.menu.HazardStoreMenu>>register("hazard_store",
                    () -> IMenuTypeExtension.create((id, inv, buf) ->
                            new io.github.muxue1230.mi.storage.neoforge.menu.HazardStoreMenu(id, inv, buf)));

    /** 扫描门过滤规则界面（S1-3b）。 */
    public static final DeferredHolder<MenuType<?>, MenuType<io.github.muxue1230.mi.storage.neoforge.menu.ScanGateMenu>> SCAN_GATE =
            MENUS.<MenuType<io.github.muxue1230.mi.storage.neoforge.menu.ScanGateMenu>>register("scan_gate",
                    () -> IMenuTypeExtension.create((id, inv, buf) ->
                            new io.github.muxue1230.mi.storage.neoforge.menu.ScanGateMenu(id, inv, buf)));

    /** 码垛机 / 拆垛机界面（S1）。 */
    public static final DeferredHolder<MenuType<?>, MenuType<io.github.muxue1230.mi.storage.neoforge.menu.PalletMachineMenu>> PALLET_MACHINE =
            MENUS.<MenuType<io.github.muxue1230.mi.storage.neoforge.menu.PalletMachineMenu>>register("pallet_machine",
                    () -> IMenuTypeExtension.create((id, inv, buf) ->
                            new io.github.muxue1230.mi.storage.neoforge.menu.PalletMachineMenu(id, inv, buf)));

    private MiStorageMenus() {}
}