package io.github.wblnn.mistorage.neoforge;

import io.github.wblnn.mistorage.MiStorageIds;

import io.github.wblnn.mistorage.neoforge.menu.CrateMenu;
import io.github.wblnn.mistorage.neoforge.menu.RackMenu;
import io.github.wblnn.mistorage.neoforge.menu.SorterMenu;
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

    private MiStorageMenus() {}
}