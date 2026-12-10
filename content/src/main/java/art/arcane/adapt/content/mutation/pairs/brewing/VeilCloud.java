package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthVeil;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Stealth, first ability: a lingering cloud you threw hides you and your teammates inside it, as Smoke
 * Pellet does, for part of the cloud's life. From the second level, mobs inside it lose their targets.
 */
public final class VeilCloud extends PairAbility<VeilCloud.Config> {
  private final CloudFields clouds = new CloudFields();
  private static final long CLOUD_MILLIS = 30_000L;
  private final Map<UUID, Veil> veils = new ConcurrentHashMap<>();

  public VeilCloud(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gray_dye"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().hiddenShareByLevel, level), 0), 1);
    statLore(v, level >= getConfig().targetDropLevel ? "+" : "-", 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(LingeringPotionSplashEvent e) {
    if (!e.isCancelled() && e.potion().shooter() instanceof PlayerRef thrower && getActiveLevel(thrower) > 0) {
      fire(thrower, null, e.cloud().location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AreaEffectCloudApplyEvent e) {
    Veil veil = e.isCancelled() ? null : veils.get(e.cloud().uuid());
    if (veil == null || !(e.source() instanceof PlayerRef thrower)) {
      return;
    }
    boolean hiding = veil.until() >= System.currentTimeMillis();
    for (LivingRef living : e.affected()) {
      if (hiding && living instanceof PlayerRef player && (player.uuid().equals(thrower.uuid()) || thrower.isOnTeamWith(player))) {
        StealthVeil.veil(player);
      } else if (veil.level() >= getConfig().targetDropLevel && living instanceof MobRef mob) {
        LoseTarget.drop(mob);
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LingeringPotionSplashEvent e = context(LingeringPotionSplashEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    veils.values().removeIf((Veil veil) -> veil.until() + CLOUD_MILLIS < now);
    veils.put(e.cloud().uuid(), new Veil(use.level(),
        now + Math.round(CLOUD_MILLIS * byLevel(getConfig().hiddenShareByLevel, use.level()))));
    clouds.open(e.cloud().location(), 3.0D, (int) (CLOUD_MILLIS / 50L), Rgb.of(0x3A3A4A), true);
    return Outcome.INSTANT;
  }

  private record Veil(int level, long until) {
  }

  @ConfigDescription("Lingering clouds you throw hide you inside them and, later, make mobs inside lose their targets.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the cloud's life it hides you at levels 1, 2 and 3.", impact = "Higher values hide you longer.")
    double[] hiddenShareByLevel = {0.4D, 0.7D, 1D};
    @ConfigDoc(value = "Level from which mobs inside lose their targets.", impact = "Lower values drop targets sooner.")
    int targetDropLevel = 2;
  }
}
