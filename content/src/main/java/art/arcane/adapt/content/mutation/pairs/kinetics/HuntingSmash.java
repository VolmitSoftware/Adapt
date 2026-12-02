package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterPredatorFocus;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kinetics leading Hunter, first ability: every mob a smash or Comet's wave hits is marked as wounded prey, and your
 * next melee hit on it counts extra Predator Focus stacks.
 */
public final class HuntingSmash extends PairAbility<HuntingSmash.Config> {
  private static final Id CUE_MARK = Id.adapt("kinetics/hunting_mark");
  private static final Rgb BLOOD = Rgb.of(0x8A0303);
  private static final int MAX_MARKS = 64;
  private final Map<UUID, Mark> marks = new ConcurrentHashMap<>();

  public HuntingSmash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crimson_roots"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().stacksByLevel, level), 0), 1);
  }

  @Override
  public void unregister() {
    marks.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0) {
      fire(p, e.target(), p.location(), false);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef p) || marks.isEmpty()) {
      return;
    }
    Mark mark = marks.get(e.entity().uuid());
    if (mark == null || !mark.player().equals(p.uuid()) || mark.until() < System.currentTimeMillis()
        || e.cause() != DamageCause.ENTITY_ATTACK
        || KineticsKit.learned(HunterPredatorFocus.ID, p) <= 0) {
      return;
    }
    marks.remove(e.entity().uuid());
    e.setDamage(e.damage() * (1D + (mark.stacks() * getConfig().perStackBonus)));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    List<LivingRef> hit = new ArrayList<>();
    if (use.target() != null && use.target().isValid()) {
      hit.add(use.target());
    }
    if (KineticsKit.learned(Comet.ID, p) > 0) {
      for (LivingRef foe : KineticsKit.foes(this, p, p.location(), getConfig().waveRadius, KineticsKit.MAX_CREATURES)) {
        if (use.target() == null || !foe.uuid().equals(use.target().uuid())) {
          hit.add(foe);
        }
      }
    }
    if (hit.isEmpty()) {
      return Outcome.MISSED;
    }
    long until = System.currentTimeMillis() + getConfig().markMillis;
    marks.values().removeIf((Mark mark) -> mark.until() < System.currentTimeMillis());
    int stacks = byLevel(getConfig().stacksByLevel, use.level());
    for (LivingRef target : hit) {
      if (marks.size() >= MAX_MARKS) {
        break;
      }
      marks.put(target.uuid(), new Mark(p.uuid(), stacks, until));
      if (MarkPort.current().renders(p)) {
        int ticks = (int) (getConfig().markMillis / 50L);
        MarkPort.current().entity(getId().toString(), target.uuid().toString(), p, target, MarkStyle.outline(BLOOD), ticks);
        MarkPort.current().entityText(getId().toString(), target.uuid() + ":stacks", p, target, List.of("x" + stacks),
            MarkStyle.outline(BLOOD), ticks);
      }
      cue(target.location().add(0D, target.height() * 0.5D, 0D), KineticsKit.cue(CUE_MARK, this), FxPriority.COMBAT, FxKind.FUNCTIONAL, p, (FxEmitter fx) -> fx
          .only(p).dustBurst(BLOOD, 6, 0.3D, 1F));
    }
    return Outcome.INSTANT;
  }

  private record Mark(UUID player, int stacks, long until) {
  }

  @ConfigDescription("Mobs your smash hits are marked as prey; your next hit on one counts extra Predator Focus stacks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra Predator Focus stacks the next hit counts at levels 1, 2 and 3.", impact = "Higher values make the follow-up hit harder.")
    int[] stacksByLevel = {1, 2, 3};
    @ConfigDoc(value = "Damage each extra stack adds, as a share; matches Predator Focus.", impact = "Higher values make each stack worth more.")
    double perStackBonus = 0.07D;
    @ConfigDoc(value = "Time a mark lasts, in milliseconds.", impact = "Higher values leave longer to follow up.")
    long markMillis = 10_000L;
    @ConfigDoc(value = "Reach of Comet's wave for marking, in blocks.", impact = "Higher values mark mobs farther from the smash.")
    double waveRadius = 4D;
  }
}
