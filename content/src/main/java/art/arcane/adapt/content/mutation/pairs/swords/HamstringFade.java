package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.adaptation.sword.SwordsHamstring;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Swords leading Stealth, second ability: a mob you Hamstrung loses you once you sneak a few blocks from it, even
 * when it was already hunting you, and cannot pick you up again until the hamstring wears off.
 */
public final class HamstringFade extends PairAbility<HamstringFade.Config> {
  private final Map<UUID, Hamstrung> marks = new ConcurrentHashMap<>();

  public HamstringFade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_boots"));
    requires(SwordsHamstring.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().distanceByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || !(combat.target() instanceof MobRef mob)) {
      return;
    }
    PlayerRef player = combat.attacker();
    SwordsHamstring hamstring = hamstring();
    int hamstringLevel = hamstring == null ? 0 : SwordsKit.level(player, hamstring);
    if (getActiveLevel(player) <= 0 || hamstringLevel <= 0 || !hamstring.isFleeing(combat.target())) {
      return;
    }
    long now = System.currentTimeMillis();
    marks.values().removeIf((Hamstrung mark) -> mark.until() < now);
    if (marks.size() >= getConfig().maxMarks && !marks.containsKey(mob.uuid())) {
      return;
    }
    marks.put(mob.uuid(), new Hamstrung(player.uuid(), mob, now + hamstring.getDurationTicks(hamstringLevel) * 50L, false));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!e.changedBlock() || !player.isSneaking() || marks.isEmpty()) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    double reach = byLevel(getConfig().distanceByLevel, level);
    long now = System.currentTimeMillis();
    for (Hamstrung mark : marks.values()) {
      if (mark.player().equals(player.uuid()) && !mark.faded() && mark.until() >= now && mark.mob().isValid()
          && mark.mob().location().world().uid().equals(e.to().world().uid())
          && mark.mob().location().distanceSquared(e.to()) >= reach * reach) {
        fire(player, mark.mob(), mark.mob().location(), false, mark);
      }
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityTargetEvent e) {
    if (!(e.target() instanceof PlayerRef player)) {
      return;
    }
    Hamstrung mark = marks.get(e.entity().uuid());
    if (mark == null || !mark.faded() || !mark.player().equals(player.uuid())) {
      return;
    }
    if (mark.until() < System.currentTimeMillis()) {
      marks.remove(e.entity().uuid(), mark);
      return;
    }
    e.setCancelled(true);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    marks.values().removeIf((Hamstrung mark) -> mark.player().equals(id));
  }

  @Override
  public Outcome run(BlockUse use) {
    Hamstrung mark = context(Hamstrung.class);
    if (mark == null) {
      return Outcome.MISSED;
    }
    MobRef mob = mark.mob();
    marks.put(mob.uuid(), new Hamstrung(mark.player(), mob, mark.until(), true));
    LivingRef hunted = mob.target();
    if (hunted != null && hunted.uuid().equals(use.player().uuid())) {
      LoseTarget.drop(mob);
    }
    if (!FidelityKit.outline("adapt:swords/hamstring_fade", use.player(), mob, Rgb.of(0x9A9A9A), 10)) {
      fx(mob.location().add(0, 1.6D, 0), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player())
          .only(use.player()).particle(Particles.SMOKE, 1, 0D, 0D, 0D, 0.08D, 0.004D);
    }
    return Outcome.lasting(mob, (int) Math.max(1L, (mark.until() - System.currentTimeMillis()) / 50L));
  }

  private static @Nullable SwordsHamstring hamstring() {
    SwordsHamstring hamstring = PairAbility.owned(SwordsHamstring.ID, SwordsHamstring.class);
    return hamstring != null && hamstring.isEnabled() ? hamstring : null;
  }

  private record Hamstrung(UUID player, MobRef mob, long until, boolean faded) {
  }

  @ConfigDescription("A mob you hamstrung loses you once you sneak far enough from it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks you must sneak away from a hamstrung mob at levels 1, 2 and 3.", impact = "Lower values let you slip away sooner.")
    double[] distanceByLevel = {4D, 3D, 2D};
    @ConfigDoc(value = "Most hamstrung mobs remembered at once across all players.", impact = "Lower values bound the bookkeeping on busy servers.")
    int maxMarks = 128;
  }
}
