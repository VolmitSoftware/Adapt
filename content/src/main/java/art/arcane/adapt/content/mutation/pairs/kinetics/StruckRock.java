package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

/**
 * Kinetics leading Pickaxe, third ability: every natural block mined with a pickaxe stores one block of smash height.
 * The next mace hit spends all of it as a smash from that height, on the ground, and the fall is put back after.
 */
public final class StruckRock extends PairAbility<StruckRock.Config> {
  static final Id CUE = Id.adapt("kinetics/struck_rock");
  private static final Id SMASH = Id.minecraft("item.mace.smash_ground");
  private final Map<UUID, Weight> weights = playerState();

  public StruckRock(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("raw_iron_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().capByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().holdTicks * 50D, 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef p = e.player();
    BlockRef block = e.block();
    int level = getActiveLevel(p);
    if (level <= 0 || !ItemKinds.isPickaxe(p.inventory().mainHand()) || XpProvenance.wasPlaced(block)
        || Mutations.farmed(block)) {
      return;
    }
    long now = AdaptApi.clock().tick();
    Weight old = weights.get(p.uuid());
    int stored = old != null && old.until() >= now ? old.blocks() : 0;
    int next = Math.min((int) byLevel(getConfig().capByLevel, level), stored + 1);
    weights.put(p.uuid(), new Weight(next, now + getConfig().holdTicks));
    HudStatus.show(p, TextFormat.GRAY + Text.key(PairMessages.signatureKey(getSlot()) + ".stored").resolve(p) + " " + next);
  }

  /** Paper and the mod loaders: raise the fall before vanilla scores the mace hit. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PrePlayerAttackEntityEvent e) {
    if (e.willAttack() && e.attacked() instanceof LivingRef target) {
      spend(e.player(), target);
    }
  }

  /** Spigot posts no pre-attack event: MaceSmash adds the missing smash to this hit at HIGH instead. */
  @Handle(priority = EventPriority.LOW)
  public void on(EntityDamageByEntityEvent e) {
    if (e.cause() == DamageCause.ENTITY_ATTACK && e.damager() instanceof PlayerRef p && e.entity() instanceof LivingRef target) {
      spend(p, target);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    weights.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    weights.remove(e.player().uuid());
  }

  private void spend(PlayerRef p, LivingRef target) {
    Weight weight = weights.get(p.uuid());
    if (weight == null || getActiveLevel(p) <= 0 || !ItemKinds.isMace(p.inventory().mainHand())) {
      return;
    }
    if (weight.until() < AdaptApi.clock().tick()) {
      weights.remove(p.uuid(), weight);
      return;
    }
    fire(p, target, target.location(), false, weight);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Weight weight = context(Weight.class);
    LivingRef target = use.target();
    if (weight == null || target == null || weight.blocks() <= 0 || !weights.remove(p.uuid(), weight)
        || !MaceSmash.forceHeight(p, weight.blocks())) {
      return Outcome.MISSED;
    }
    BlockRef ground = KineticsKit.ground(target);
    cue(target.location(), new FxCue(CUE, KineticsKit.args(this).integer("blocks", weight.blocks()).id("block", ground.type())
            .number("radius", Math.max(1D, target.width() * 2D)).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(ground.state()), 10, 0D, 0.1D, 0D, 0.6D, 0.1D)
            .sound(SMASH, 0.9F, 1F));
    return Outcome.QUIET;
  }

  /** Mined weight: blocks of smash height and the tick it lapses. */
  record Weight(int blocks, long until) {
  }

  /** The height stored for the player now, 0 when none or lapsed. */
  int stored(PlayerRef p) {
    Weight weight = weights.get(p.uuid());
    return weight == null || weight.until() < AdaptApi.clock().tick() ? 0 : weight.blocks();
  }

  @ConfigDescription("Mining natural blocks with a pickaxe stores weight. Your next mace hit spends it as a smash, no fall needed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most smash height stored at levels 1, 2 and 3, in blocks.", impact = "Higher values let a long dig load a bigger hit.")
    int[] capByLevel = {6, 9, 12};
    @ConfigDoc(value = "How long stored weight is held after the last block mined, in ticks.", impact = "Higher values give more time to switch to the mace.")
    long holdTicks = 600L;
  }
}
