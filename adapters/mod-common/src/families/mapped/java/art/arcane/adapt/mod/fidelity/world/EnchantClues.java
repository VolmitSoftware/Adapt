package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.mod.platform.ModPlatform;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.enchantment.Enchantment;

/** The network ids an enchanting table uses for its clues, both ways. */
final class EnchantClues {
    static final int NONE = -1;

    private EnchantClues() {
    }

    static int id(Id enchantment) {
        Registry<Enchantment> registry = registry();
        if (registry == null || enchantment == null) {
            return NONE;
        }
        Enchantment value = registry.get(ModConversions.identifier(enchantment));
        return value == null ? NONE : registry.getId(value);
    }

    static Id key(int id) {
        Registry<Enchantment> registry = registry();
        if (registry == null || id < 0) {
            return null;
        }
        Enchantment value = registry.byId(id);
        ResourceLocation key = value == null ? null : registry.getKey(value);
        return key == null ? null : ModConversions.id(key);
    }

    private static Registry<Enchantment> registry() {
        MinecraftServer server = ModPlatform.server();
        return server == null ? null : server.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
    }
}
