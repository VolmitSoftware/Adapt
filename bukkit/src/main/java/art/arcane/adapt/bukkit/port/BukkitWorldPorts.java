package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.Adapt;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.api.world.AnvilLimitPort;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.CloudPort;
import art.arcane.adapt.api.world.DestroySpeedPort;
import art.arcane.adapt.api.world.EntitySnapshotPort;
import art.arcane.adapt.api.world.FallingBlockPort;
import art.arcane.adapt.api.world.FireworkPort;
import art.arcane.adapt.api.world.ItemComponentPort;
import art.arcane.adapt.api.world.LootPort;
import art.arcane.adapt.api.world.MerchantPort;
import art.arcane.adapt.api.world.RedstonePort;
import art.arcane.adapt.api.world.UseTimePort;
import art.arcane.adapt.engine.fx.ViewerDisplayPort;
import art.arcane.adapt.engine.fx.ViewerGlowPort;
import art.arcane.adapt.engine.protection.ProtectionProbePort;
import art.arcane.adapt.engine.integration.HiddenOrePort;
import art.arcane.adapt.engine.integration.IrisTreeFellerPort;
import art.arcane.adapt.engine.data.BlockStorePort;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.engine.skill.SkillRegistryPort;
import art.arcane.adapt.engine.world.EntityMarkerPort;
import art.arcane.adapt.engine.world.PlaceholderPort;
import art.arcane.adapt.engine.world.PlayerSessionPort;
import art.arcane.adapt.engine.world.PlayerTransferPort;

public final class BukkitWorldPorts {
  private static BukkitAnvilLimitPort anvilLimits;
  private static BukkitDestroySpeedPort destroySpeeds;
  private static BukkitMerchantPort merchants;

  private BukkitWorldPorts() {
  }

  public static void install(Adapt plugin) {
    AdaptPorts.install(PlayerTransferPort.class, new BukkitPlayerTransferPort());
    AdaptPorts.install(PlaceholderPort.class, new BukkitPlaceholderPort());
    AdaptPorts.install(SkillRegistryPort.class, new BukkitSkillRegistryPort());
    AdaptPorts.install(PlayerSessionPort.class, new BukkitPlayerSessionPort());
    AdaptPorts.install(WorldDataPort.class, new BukkitWorldDataPort());
    AdaptPorts.install(BlockStorePort.class, new BukkitBlockStorePort());
    AdaptPorts.install(ProtectionProbePort.class, new BukkitProtectionProbePort());
    AdaptPorts.install(HiddenOrePort.class, new BukkitHiddenOrePort());
    AdaptPorts.install(IrisTreeFellerPort.class, new BukkitIrisTreeFellerPort());
    AdaptPorts.install(ViewerDisplayPort.class, new BukkitViewerDisplayPort());
    AdaptPorts.install(ViewerGlowPort.class, new BukkitViewerGlowPort());
    AdaptPorts.install(EntityMarkerPort.class, new BukkitEntityMarkerPort());
    AdaptPorts.install(AccentPort.class, new BukkitAccentPort());
    anvilLimits = BukkitAnvilLimitPort.install(plugin);
    AdaptPorts.install(AnvilLimitPort.class, anvilLimits);
    AdaptPorts.install(LootPort.class, new BukkitLootPort());
    AdaptPorts.install(UseTimePort.class, new BukkitUseTimePort());
    AdaptPorts.install(EntitySnapshotPort.class, new BukkitEntitySnapshotPort());
    AdaptPorts.install(CloudPort.class, new BukkitCloudPort());
    AdaptPorts.install(ItemComponentPort.class, new BukkitItemComponentPort());
    AdaptPorts.install(FireworkPort.class, new BukkitFireworkPort());
    AdaptPorts.install(FallingBlockPort.class, new BukkitFallingBlockPort());
    merchants = BukkitMerchantPort.install(plugin);
    AdaptPorts.install(MerchantPort.class, merchants);
    AdaptPorts.install(BreakWavePort.class, new BukkitBreakWavePort());
    AdaptPorts.install(RedstonePort.class, BukkitRedstonePort.install(plugin.getServer()));
    destroySpeeds = BukkitDestroySpeedPort.install(plugin);
    AdaptPorts.install(DestroySpeedPort.class, destroySpeeds);
  }

  public static void uninstall() {
    AdaptPorts.uninstall(PlayerTransferPort.class);
    AdaptPorts.uninstall(PlaceholderPort.class);
    AdaptPorts.uninstall(SkillRegistryPort.class);
    AdaptPorts.uninstall(PlayerSessionPort.class);
    AdaptPorts.uninstall(WorldDataPort.class);
    AdaptPorts.uninstall(BlockStorePort.class);
    AdaptPorts.uninstall(ProtectionProbePort.class);
    AdaptPorts.uninstall(HiddenOrePort.class);
    AdaptPorts.uninstall(IrisTreeFellerPort.class);
    AdaptPorts.uninstall(ViewerDisplayPort.class);
    AdaptPorts.uninstall(ViewerGlowPort.class);
    AdaptPorts.uninstall(EntityMarkerPort.class);
    AdaptPorts.uninstall(AccentPort.class);
    AdaptPorts.uninstall(AnvilLimitPort.class);
    AdaptPorts.uninstall(LootPort.class);
    AdaptPorts.uninstall(UseTimePort.class);
    AdaptPorts.uninstall(EntitySnapshotPort.class);
    AdaptPorts.uninstall(CloudPort.class);
    AdaptPorts.uninstall(ItemComponentPort.class);
    AdaptPorts.uninstall(FireworkPort.class);
    AdaptPorts.uninstall(FallingBlockPort.class);
    AdaptPorts.uninstall(MerchantPort.class);
    AdaptPorts.uninstall(BreakWavePort.class);
    AdaptPorts.uninstall(RedstonePort.class);
    AdaptPorts.uninstall(DestroySpeedPort.class);
    if (destroySpeeds != null) {
      destroySpeeds.uninstall();
      destroySpeeds = null;
    }
    if (merchants != null) {
      merchants.uninstall();
      merchants = null;
    }
    if (anvilLimits != null) {
      anvilLimits.uninstall();
      anvilLimits = null;
    }
  }
}
