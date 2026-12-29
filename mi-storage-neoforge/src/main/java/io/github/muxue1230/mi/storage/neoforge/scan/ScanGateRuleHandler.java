package io.github.muxue1230.mi.storage.neoforge.scan;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * 扫描门过滤规则的**服务端**应用逻辑（不含界面，可被 gametest 直接调）。
 *
 * <p>规则格式与分拣器一致：</p>
 * <ul>
 *   <li>{@code label:<子串>} —— 子串非空</li>
 *   <li>{@code item:<namespace:id>} —— 必须是已注册物品</li>
 *   <li>空串 —— 清空过滤（不再产生脉冲）</li>
 * </ul>
 *
 * <p>其余一律拒绝并**保留旧规则**（返回 false）。</p>
 */
public final class ScanGateRuleHandler {
    /** 单条规则最大长度，防止网络包/存档塞入超长字符串。 */
    public static final int MAX_RULE_LENGTH = 128;

    private ScanGateRuleHandler() {}

    /** 格式校验。空串合法（表示清空）；超长一律拒绝。 */
    public static boolean validRule(String rule) {
        if (rule == null || rule.length() > MAX_RULE_LENGTH) {
            return false;
        }
        if (rule.isEmpty()) {
            return true;
        }
        if (rule.startsWith("label:")) {
            return rule.length() > "label:".length();
        }
        if (rule.startsWith("item:")) {
            String id = rule.substring("item:".length());
            if (id.isEmpty()) {
                return false;
            }
            ResourceLocation rl = ResourceLocation.tryParse(id);
            return rl != null && BuiltInRegistries.ITEM.containsKey(rl);
        }
        return false;
    }

    /**
     * 校验并应用过滤规则。
     *
     * @return true 表示已应用；false 表示规则非法 / 目标方块不是扫描门（旧规则保持不变）
     */
    public static boolean apply(ServerLevel level, BlockPos pos, String rule) {
        if (level == null || pos == null) {
            return false;
        }
        if (!validRule(rule)) {
            return false;
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof ScanGateBlockEntity gate)) {
            return false;
        }
        gate.setFilter(rule);
        return true;
    }
}
