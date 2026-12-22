package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.adaptation.chronos.ChronosAberrantTouch;
import art.arcane.adapt.content.adaptation.chronos.ChronosRoot;
import art.arcane.adapt.content.adaptation.ranged.HeartseekerGuidance;
import art.arcane.adapt.content.adaptation.taming.upgraded.BeastmastersWhistle;
import art.arcane.adapt.content.adaptation.taming.upgraded.OneMind;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Taming leading Chronos, second ability: the creature you send your pack at with the Beastmaster's Whistle is rooted,
 * as Aberrant Touch roots, the moment the first pet bites it.
 */
public final class FrozenQuarry extends PairAbility<FrozenQuarry.Config> {
  private final Map<UUID, Mark> marks = playerState();

  public FrozenQuarry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ice"));
    requires(ChronosAberrantTouch.ID, OneMind.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().rootTicksByLevel, level) * 50D, 1), 1);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEntityEvent e) {
    if (e.hand() == Hand.MAIN_HAND && e.clicked() instanceof LivingRef clicked && sends(e.player())) {
      mark(e.player(), clicked);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    if (e.hand() == Hand.MAIN_HAND && e.action().isRightClick() && sends(e.player())) {
      LivingRef aimed = HeartseekerGuidance.lockCandidate(e.player(), getConfig().markRange);
      if (aimed != null) {
        mark(e.player(), aimed);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    LivingRef pet = PetEvents.biter(e);
    PlayerRef owner = PetEvents.owner(pet);
    if (owner == null) {
      return;
    }
    Mark mark = marks.get(owner.uuid());
    if (mark == null || !mark.target.equals(e.entity().uuid())) {
      return;
    }
    marks.remove(owner.uuid());
    if (System.currentTimeMillis() <= mark.until && getActiveLevel(owner) > 0
        && PetEvents.level(ChronosAberrantTouch.ID, owner) > 0) {
      fire(owner, (LivingRef) e.entity(), e.entity().location(), false);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    marks.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef victim = use.target();
    if (victim == null || victim.isDead()) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().rootTicksByLevel, use.level());
    if (!TimePort.current().scale(victim, 0D, ticks)) {
      ChronosRoot.root(victim, ticks, getConfig().rootAmplifier);
    }
    double middle = victim.height() * 0.5D;
    cue(victim.location(), new FxCue(TamingDeclarations.CUE_FROZEN_QUARRY, FxArgs.builder().integer("ticks", ticks).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback.particle(TamingLooks.sand(), 8, 0D, middle, 0D, 0.4D, 0D)
            .dustRing(SkillMaterial.CHRONOS_BRASS, 0.6D, 10, 1F));
    return Outcome.INSTANT;
  }

  private void mark(PlayerRef player, LivingRef target) {
    if (!(target instanceof PlayerRef) && !PetEvents.ownedBy(target, player)) {
      marks.put(player.uuid(), new Mark(target.uuid(), System.currentTimeMillis() + getConfig().markMillis));
    }
  }

  private boolean sends(PlayerRef player) {
    if (player.isSneaking() || getActiveLevel(player) <= 0 || !holdsWhistle(player)) {
      return false;
    }
    OneMind mind = PairAbility.owned(OneMind.ID, OneMind.class);
    return mind != null && mind.isEnabled() && mind.getActiveLevel(player) > 0;
  }

  private static boolean holdsWhistle(PlayerRef player) {
    return AdaptApi.content().item(BeastmastersWhistle.ID).map(whistle -> whistle.is(player.inventory().mainHand())).orElse(false);
  }

  /** The creature the player last sent the pack at, or null. */
  @Nullable UUID marked(PlayerRef player) {
    Mark mark = marks.get(player.uuid());
    return mark == null ? null : mark.target;
  }

  private record Mark(UUID target, long until) {
  }

  @ConfigDescription("The first pet bite on the creature you sent the pack at roots it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the marked creature is rooted at levels 1, 2 and 3.", impact = "Higher values hold it in place longer.")
    int[] rootTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Slowness amplifier of the root.", impact = "Higher values hold the creature more firmly.")
    int rootAmplifier = 6;
    @ConfigDoc(value = "How long a sent mark waits for the first bite, in milliseconds.", impact = "Higher values let slower pets still root it.")
    long markMillis = 10_000L;
    @ConfigDoc(value = "Farthest creature the whistle marks by looking at it, in blocks.", impact = "Higher values mark creatures farther away.")
    double markRange = 32D;
  }
}
