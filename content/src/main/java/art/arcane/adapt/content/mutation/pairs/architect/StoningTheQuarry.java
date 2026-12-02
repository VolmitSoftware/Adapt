package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.architect.ArchitectMarks;
import art.arcane.adapt.content.adaptation.hunter.HunterBloodTrail;
import art.arcane.adapt.content.adaptation.hunter.HunterPredatorFocus;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Hunter, third ability: Brickbat hits on a mob build focus on it the way Predator Focus does, each
 * stack making the next brick hit harder, and with Blood Trail the wounded mob stays marked.
 */
public final class StoningTheQuarry extends PairAbility<StoningTheQuarry.Config> {
  private static final Id GLOWING = Id.minecraft("glowing");
  private final BrickbatHits hits = new BrickbatHits();
  private final Map<UUID, Focus> focus = new ConcurrentHashMap<>();

  /** One thrower's focus on one target. */
  record Focus(UUID target, int stacks, long atMillis) {
  }

  public StoningTheQuarry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("flint"));
    BrickbatHits.onModded(Id.adapt("architect/stoning_the_quarry"), this::seen);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stacksByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    seen(BrickbatHits.of(e));
  }

  private void seen(@Nullable BrickbatHits.Throw hit) {
    if (hit != null && hit.target() != null && getActiveLevel(hit.thrower()) > 0) {
      hits.expect(hit);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    BrickbatHits.Throw hit = hits.landing(e);
    if (hit != null) {
      fire(hit.thrower(), hit.target(), hit.impact(), false, e);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    hits.forget(e.player().uuid());
    focus.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    if (e == null || !(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    boolean acted = false;
    HunterPredatorFocus predator = owned(HunterPredatorFocus.ID, HunterPredatorFocus.class);
    if (predator != null && Parents.level(predator, player) > 0) {
      long now = System.currentTimeMillis();
      Focus last = focus.get(player.uuid());
      int stacks = last != null && last.target().equals(target.uuid()) && now - last.atMillis() <= getConfig().decayMillis
          ? last.stacks() : 0;
      if (stacks > 0) {
        e.setDamage(e.damage() * (1D + (stacks * getConfig().perStackBonus)));
      }
      focus.put(player.uuid(), new Focus(target.uuid(), Math.min(byLevel(getConfig().stacksByLevel, use.level()), stacks + 1), now));
      acted = true;
    }
    HunterBloodTrail trail = owned(HunterBloodTrail.ID, HunterBloodTrail.class);
    if (trail != null && Parents.level(trail, player) > 0) {
      if (!ArchitectMarks.outline(player, getId().toString(), target, Rgb.of(0xC03030), getConfig().markTicks)) {
        target.addEffect(EffectInstance.of(GLOWING, getConfig().markTicks, 0));
      }
      cue(target.location().add(0D, 0.5D, 0D), FxCue.of(ArchitectDeclarations.Cues.QUARRY_FOCUS), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback.burst(Particles.DAMAGE_INDICATOR, 4, 0.3D));
      acted = true;
    }
    return acted ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Brickbat hits build Predator Focus on their target and mark it with Blood Trail.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most focus stacks bricks build on one target at levels 1, 2 and 3.", impact = "Higher values ramp brick damage further.")
    int[] stacksByLevel = {2, 3, 4};
    @ConfigDoc(value = "Damage share each focus stack adds to the next brick.", impact = "Higher values ramp harder.")
    double perStackBonus = 0.1D;
    @ConfigDoc(value = "How long focus lasts between hits, in milliseconds.", impact = "Higher values keep focus between slower throws.")
    long decayMillis = 6_000L;
    @ConfigDoc(value = "Ticks a brick-wounded mob stays marked with Blood Trail.", impact = "Higher values keep prey visible longer.")
    int markTicks = 100;
  }
}
