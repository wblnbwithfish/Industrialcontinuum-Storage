package io.github.wblnn.mistorage.port;

import io.github.wblnn.mistorage.data.RackStorage;

/**
 * 货架宿主：持有整个货架库位状态的方块实体。
 *
 * <p>{@link StorageInventoryProvider} 属于 vanilla-only 逻辑模块，不能引用 neoforge 的
 * {@code RackControllerBlockEntity}；反过来方块实体实现这个接口即可被识别。
 * 这样「provider 解析真实宿主」不需要任何跨模块 import。</p>
 */
public interface RackHost {
    /** 宿主持有的库位状态；同一个实例在宿主生命周期内保持稳定。 */
    RackStorage storage();
}
