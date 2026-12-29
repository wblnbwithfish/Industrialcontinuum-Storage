package io.github.muxue1230.mi.storage.port;

import io.github.muxue1230.mi.storage.data.RackStorage;

/**
 * 货架宿主：持有整个货架库位状态的方块实体。
 *
 * <p>{@link StorageInventoryProvider} 属于 vanilla-only 逻辑模块，不能引用 neoforge 的
 * {@code RackControllerBlockEntity}；反过来方块实体实现这个接口即可被识别。
 * 这样「provider 解析真实宿主」不需要任何跨模块 import。</p>
 *
 * <p>自统一整库宿主起，{@code RackHost} 也是 {@link StorageHost}：货架控制器与立体仓库 /
 * 料箱穿梭库 / 驶入式货架 / 料仓等一样参与统一整库 view/handle、库位数据库与 LOC_* 指令。
 * 货架仍保留 {@link #storage()} 供 O(1) 的索引/汇总快路径使用。</p>
 */
public interface RackHost extends StorageHost {
    /** 宿主持有的库位状态；同一个实例在宿主生命周期内保持稳定。 */
    RackStorage storage();
}
