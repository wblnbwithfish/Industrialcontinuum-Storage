package io.github.muxue1230.mi.storage.gametest;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.muxue1230.mi.storage.neoforge.MiStorageBlocks;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 生存配方与研究树验收测试：
 * 1. MiStorageBlocks.ITEMS 全部已注册物品均在 RecipeManager 中存在至少一条已加载配方；
 * 2. 11 个规范研究主题 JSON 均在类路径可读、可解析为 JSON 对象，且联合解锁全部已注册物品。
 */
@GameTestHolder("mi_storage")
@PrefixGameTestTemplate(false)
public final class RecipeAndResearchGameTests {
    private static final String TEMPLATE = "empty";

    private static final List<String> CANONICAL_TOPICS = List.of(
            "unit_load",
            "bulk_handling",
            "wms_data",
            "pallet_automation",
            "bulk_yards_and_silos",
            "fluid_and_gas_vessels",
            "high_density_racks",
            "automated_warehousing",
            "cryo_and_sphere_vessels",
            "controlled_zones",
            "mobile_logistics"
    );

    public RecipeAndResearchGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void all_registered_items_have_loaded_recipes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        HolderLookup.Provider registries = level.registryAccess();

        Set<Item> craftedItems = new HashSet<>();
        for (RecipeHolder<?> holder : level.getRecipeManager().getRecipes()) {
            ItemStack result = holder.value().getResultItem(registries);
            if (!result.isEmpty()) {
                craftedItems.add(result.getItem());
            }
        }

        var entries = MiStorageBlocks.ITEMS.getEntries();
        helper.assertTrue(entries.size() >= 38,
                "MiStorageBlocks.ITEMS 应至少包含 38 个已注册物品（实际 " + entries.size() + "）");

        List<ResourceLocation> missing = new ArrayList<>();
        for (var entry : entries) {
            if (!craftedItems.contains(entry.get())) {
                missing.add(entry.getId());
            }
        }
        helper.assertTrue(missing.isEmpty(),
                "以下已注册物品缺少已加载配方: " + missing);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public void all_research_topics_exist_parse_and_unlock_all_items(GameTestHelper helper) {
        Set<ResourceLocation> unlockedIds = new HashSet<>();

        for (String topic : CANONICAL_TOPICS) {
            String resourcePath = "data/mi_storage/mi/research/" + topic + ".json";
            InputStream stream = RecipeAndResearchGameTests.class.getResourceAsStream("/" + resourcePath);
            if (stream == null) {
                stream = RecipeAndResearchGameTests.class.getClassLoader().getResourceAsStream(resourcePath);
            }
            helper.assertTrue(stream != null, "研究主题资源不存在于类路径: " + resourcePath);

            JsonObject obj;
            try (InputStream in = stream;
                 InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                JsonElement parsed = JsonParser.parseReader(reader);
                helper.assertTrue(parsed != null && parsed.isJsonObject(),
                        "研究主题资源应解析为 JSON 对象: " + resourcePath);
                obj = parsed.getAsJsonObject();
            } catch (IOException | RuntimeException e) {
                helper.fail("读取或解析研究主题资源失败 (" + resourcePath + "): " + e.getMessage());
                return;
            }

            helper.assertTrue(obj.has("unlocks") && obj.get("unlocks").isJsonArray(),
                    "研究主题缺少 unlocks 数组: " + resourcePath);
            for (JsonElement element : obj.getAsJsonArray("unlocks")) {
                helper.assertTrue(element.isJsonPrimitive() && element.getAsJsonPrimitive().isString(),
                        "unlocks 条目应为字符串 (" + resourcePath + "): " + element);
                ResourceLocation id = ResourceLocation.parse(element.getAsString());
                helper.assertTrue(BuiltInRegistries.ITEM.containsKey(id),
                        "unlocks 引用的物品未注册 (" + resourcePath + "): " + id);
                unlockedIds.add(id);
            }
        }

        var entries = MiStorageBlocks.ITEMS.getEntries();
        helper.assertTrue(entries.size() >= 38,
                "MiStorageBlocks.ITEMS 应至少包含 38 个已注册物品（实际 " + entries.size() + "）");

        List<ResourceLocation> missingUnlocks = new ArrayList<>();
        for (var entry : entries) {
            if (!unlockedIds.contains(entry.getId())) {
                missingUnlocks.add(entry.getId());
            }
        }
        helper.assertTrue(missingUnlocks.isEmpty(),
                "以下已注册物品未被 11 个研究主题共同解锁: " + missingUnlocks);
        helper.succeed();
    }
}
