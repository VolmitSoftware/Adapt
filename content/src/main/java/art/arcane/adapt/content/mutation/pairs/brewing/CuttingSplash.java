package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.content.adaptation.sword.SwordBleed;
import art.arcane.adapt.content.adaptation.sword.SwordsBloodyBlade;
import art.arcane.adapt.content.adaptation.sword.SwordsExecutionersEdge;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Swords, first ability: your harmful splash potions make what they hit bleed, and your next sword hits
 * on a bleeding target get Executioner's Edge's bonus whatever its health.
 */
public final class CuttingSplash extends PairAbility<CuttingSplash.Config> {
  private final SwordBleed bleed = new SwordBleed(this, (PlayerRef player, double dealt) -> {
  });
  private final Map<UUID, Mark> marks = new ConcurrentHashMap<>();

  public CuttingSplash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().bleedMillisByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().executeHitsByLevel, level)), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower == null || getActiveLevel(thrower) <= 0 || !Brews.anyHarmful(e.effects()) || e.affected().isEmpty()) {
      return;
    }
    fire(thrower, null, e.potion().location(), false, e);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || marks.isEmpty()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null) {
      return;
    }
    Mark mark = marks.get(combat.target().uuid());
    long now = System.currentTimeMillis();
    if (mark == null || !mark.thrower().equals(combat.attacker().uuid())) {
      return;
    }
    if (mark.expiresAt() < now) {
      marks.remove(combat.target().uuid(), mark);
      return;
    }
    e.setDamage(e.damage() * (1D + executeBonus(combat.attacker())));
    if (mark.hits() <= 1) {
      marks.remove(combat.target().uuid(), mark);
      MarkPort.current().clearViewerKey(getId().toString(), combat.target().uuid().toString(), mark.thrower());
    } else {
      marks.put(combat.target().uuid(), new Mark(mark.thrower(), mark.hits() - 1, mark.expiresAt()));
    }
    cue(combat.target().location().add(0D, 1D, 0D), new FxCue(BrewingDeclarations.Cues.CUT_MARK_HIT,
            FxArgs.builder().vector("direction", combat.attacker().location().direction())
                .integer("left", Math.max(0, mark.hits() - 1)).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
        combat.attacker(), (FxEmitter fallback) -> fallback.particle(Particles.CRIT, 10, 0.2D, 0.3D, 0.2D, 0.1D, 0D));
  }

  @Override
  public Outcome run(BlockUse use) {
    PotionSplashEvent e = context(PotionSplashEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef thrower = use.player();
    long bleedMillis = byLevel(getConfig().bleedMillisByLevel, use.level());
    int hits = byLevel(getConfig().executeHitsByLevel, use.level());
    long now = System.currentTimeMillis();
    marks.values().removeIf((Mark mark) -> mark.expiresAt() < now);
    int cut = 0;
    for (LivingRef target : e.affected().keySet()) {
      if (target.uuid().equals(thrower.uuid()) || thrower.uuid().equals(target.tameOwner())
          || !canDamageTarget(thrower, target)) {
        continue;
      }
      if (bleed.start(target, thrower, getConfig().damagePerPulse, SwordBleed.procCount(bleedMillis))) {
        marks.put(target.uuid(), new Mark(thrower.uuid(), hits, now + bleedMillis + getConfig().markGraceMillis));
        SwordsBloodyBlade.applyBleed(target, (int) (bleedMillis / 50L), 0);
        Brews.outline(thrower, getId().toString(), target, Rgb.of(0xC03030),
            (int) ((bleedMillis + getConfig().markGraceMillis) / 50L));
        cut++;
      }
    }
    return cut > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private double executeBonus(PlayerRef player) {
    SwordsExecutionersEdge edge = PairAbility.owned(SwordsExecutionersEdge.ID, SwordsExecutionersEdge.class);
    if (edge == null || !edge.isEnabled()) {
      return getConfig().fallbackBonus;
    }
    return edge.getBonusDamage(Math.max(1, Brews.parentLevel(edge, player)));
  }

  private record Mark(UUID thrower, int hits, long expiresAt) {
  }

  @ConfigDescription("Your harmful splash potions make what they hit bleed, and your next sword hits on them execute.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a splashed target bleeds at levels 1, 2 and 3, in milliseconds.", impact = "Higher values make the bleed last longer.")
    long[] bleedMillisByLevel = {3000L, 5000L, 7000L};
    @ConfigDoc(value = "Sword hits on a bleeding target that get the execute bonus, at levels 1, 2 and 3.", impact = "Higher values give the bonus to more hits.")
    int[] executeHitsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Damage each bleed pulse deals.", impact = "Higher values make the bleed hurt more.")
    double damagePerPulse = 0.5D;
    @ConfigDoc(value = "How long the execute mark outlives the bleed, in milliseconds.", impact = "Higher values give more time to land the sword hit.")
    long markGraceMillis = 2_000L;
    @ConfigDoc(value = "Execute bonus used when Executioner's Edge is disabled, as a share of the hit.", impact = "Higher values make marked hits stronger.")
    double fallbackBonus = 0.3D;
  }
}
