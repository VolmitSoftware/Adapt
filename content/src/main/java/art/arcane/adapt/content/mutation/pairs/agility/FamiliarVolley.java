package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import org.jetbrains.annotations.Nullable;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityDodge;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Agility leading Chronos, third ability: after you sidestep a shot, Deja Vu remembers its shooter, and its next shots
 * are more likely to miss too while you keep sprinting.
 */
public final class FamiliarVolley extends PairAbility<FamiliarVolley.Config> {
  private static final Id CUE = Id.adapt("agility/familiar_volley");
  private static final Rgb CLOCK = new Rgb(214, 186, 92);
  private final AgilityMoves.DodgeSpotter dodges = new AgilityMoves.DodgeSpotter();
  private final Map<UUID, Map<UUID, Long>> remembered = playerState();

  public FamiliarVolley(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
    requires(Untouchable.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().memoryTicksByLevel, level) * 50L, 0), 2);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      dodges.before(e);
    }
  }

  /** Runs before Untouchable's HIGHEST sidestep, with the remembered shooter's extra chance. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !(e.damager() instanceof ProjectileRef shot)
        || !player.isSprinting() || shot.shooterId() == null) {
      return;
    }
    int level = getActiveLevel(player);
    Map<UUID, Long> known = remembered.get(player.uuid());
    Long at = known == null ? null : known.get(shot.shooterId());
    if (level > 0 && at != null && AgilityMoves.now() - at <= byLevel(getConfig().memoryTicksByLevel, level)
        && ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().chanceByLevel, level)) {
      fire(player, null, player.location(), false, e);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void after(EntityDamageByEntityEvent e) {
    ProjectileRef shot = dodges.dodged(e);
    if (shot != null && shot.shooterId() != null && e.entity() instanceof PlayerRef player) {
      Map<UUID, Long> known = remembered.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
      long now = AgilityMoves.now();
      known.put(shot.shooterId(), now);
      remember(player, shot.shooter());
      if (known.size() > getConfig().maxRemembered) {
        long memory = byLevel(getConfig().memoryTicksByLevel, Math.max(1, getActiveLevel(player)));
        known.values().removeIf((Long seenAt) -> now - seenAt > memory);
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(e.damager() instanceof ProjectileRef shot)) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    AgilityDodge.sidestep(this, use.player(), shot);
    cue(use.player().location(), new FxCue(CUE, FxArgs.builder().id("ability", getId()).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> { });
    return Outcome.INSTANT;
  }

  /** Marks the remembered shooter with a faint private clock outline for the dodger while the memory lasts. */
  private void remember(PlayerRef player, @Nullable EntityRef shooter) {
    if (shooter == null || !shooter.isValid() || !MarkPort.current().renders(player)) {
      return;
    }
    int memory = (int) byLevel(getConfig().memoryTicksByLevel, Math.max(1, getActiveLevel(player)));
    MarkPort.current().entity(getId().toString(), shooter.uuid().toString(), player, shooter,
        MarkStyle.outline(CLOCK).filled(0.08F), memory);
  }

  @ConfigDescription("A shooter whose shot you sidestepped misses you more often for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra miss chance against a remembered shooter at levels 1, 2 and 3.", impact = "Higher values dodge familiar shooters more.")
    double[] chanceByLevel = {0.15D, 0.25D, 0.35D};
    @ConfigDoc(value = "Ticks a shooter is remembered at levels 1, 2 and 3.", impact = "Higher values keep the edge longer.")
    long[] memoryTicksByLevel = {80L, 100L, 120L};
    @ConfigDoc(value = "Shooters remembered before old ones are forgotten.", impact = "Higher values remember more at once.")
    int maxRemembered = 16;
  }
}
