package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Stealth, first ability: a mob your pet bites loses you for a moment, so your next hit on it lands as
 * an Assassinate opening.
 */
public final class FlankingPack extends PairAbility<FlankingPack.Config> {
  private static final Rgb FLANK = Rgb.of(0x6E5A8A);
  private final Map<UUID, Long> flanked = new ConcurrentHashMap<>();

  public FlankingPack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ink_sac"));
    requires(DeathMark.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().openMillisByLevel, level), 1), 1);
    statLore(v, Format.duration(byLevel(getConfig().targetGapMillisByLevel, level), 1), 2);
  }

  @Override
  public void unregister() {
    flanked.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    LivingRef pet = PetEvents.biter(e);
    PlayerRef owner = PetEvents.owner(pet);
    if (owner == null || e.entity() instanceof PlayerRef || getActiveLevel(owner) <= 0 || deathMark(owner) == null) {
      return;
    }
    long now = System.currentTimeMillis();
    Long last = flanked.get(e.entity().uuid());
    if (last != null && now - last < byLevel(getConfig().targetGapMillisByLevel, getActiveLevel(owner))) {
      return;
    }
    fire(owner, (LivingRef) e.entity(), e.entity().location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    DeathMark mark = deathMark(use.player());
    LivingRef victim = use.target();
    if (mark == null || victim == null) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    flanked.put(victim.uuid(), now);
    if (flanked.size() > 1024) {
      flanked.values().removeIf((Long at) -> now - at > 60_000L);
    }
    mark.open(use.player(), victim, byLevel(getConfig().openMillisByLevel, use.level()));
    GuardFx.outline("taming-flanking-pack", use.player(), victim, FLANK,
        (int) (byLevel(getConfig().openMillisByLevel, use.level()) / 50L));
    cue(victim.location().add(0, victim.height(), 0), new FxCue(TamingDeclarations.CUE_FLANK_MARK,
            FxArgs.builder().vector("direction", use.player().location().direction()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
        .burst(Particles.SMOKE, 4, 0.2D));
    return Outcome.INSTANT;
  }

  private static @Nullable DeathMark deathMark(PlayerRef player) {
    DeathMark mark = PairAbility.owned(DeathMark.ID, DeathMark.class);
    return mark != null && mark.isEnabled() && mark.getActiveLevel(player) > 0 ? mark : null;
  }

  @ConfigDescription("Mobs your pets bite lose you, so your next hit lands as an Assassinate opening.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long after a bite your hit counts as unseen, at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give more time to strike.")
    long[] openMillisByLevel = {1_000L, 2_000L, 3_000L};
    @ConfigDoc(value = "Time before the same mob can be flanked again, at levels 1, 2 and 3, in milliseconds.", impact = "Lower values flank the same mob more often.")
    long[] targetGapMillisByLevel = {8_000L, 6_000L, 4_000L};
  }
}
