package art.arcane.adapt.content.mutation.pairs.pickaxe;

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
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import java.util.Map;
import java.util.UUID;

/**
 * Pickaxes leading Kinetics, second ability: every natural block you break stores momentum, and the next mace hit on a
 * creature from the ground spends it as a smash from a height, with Windburst, Breachwright and Quake Guard firing as
 * on a real fall.
 */
public final class Rockhammer extends PairAbility<Rockhammer.Config> {
  private static final Id STONE = Id.minecraft("stone");
  private static final Id CHARGE_HUM = Id.minecraft("block.respawn_anchor.charge");
  private static final Id SMASH_HEAVY = Id.minecraft("item.mace.smash_ground_heavy");
  private static final long MILLIS_PER_TICK = 50L;
  private static final int PHASE_CHARGED = 0;
  private static final int PHASE_RELEASE = 1;
  private final Map<UUID, Charge> charges = playerState();
  private final Map<UUID, Armed> armed = playerState();

  public Rockhammer(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    double cap = byLevel(c.capByLevel, level);
    statLore(v, Format.f(cap, 0), 1);
    statLore(v, Format.f(cap / c.momentumPerBlock, 0), 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef p = e.player();
    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }
    double weight;
    if (PickaxeSignals.ownNaturalBreak(e)) {
      weight = 1D;
    } else if (bonusBreak(e)) {
      weight = getConfig().bonusBreakWeight;
    } else {
      return;
    }
    store(p, level, weight, e.block());
  }

  private static boolean bonusBreak(BlockBreakEvent e) {
    PlayerRef p = e.player();
    return !e.isCancelled() && !e.protectionProbe() && BonusBreaks.isActive(p)
        && ItemKinds.isPickaxe(p.inventory().mainHand()) && !Mutations.farmed(e.block());
  }

  private void store(PlayerRef p, int level, double weight, BlockRef block) {
    Config c = getConfig();
    double cap = byLevel(c.capByLevel, level);
    long now = AdaptApi.clock().tick();
    Charge charge = charges.computeIfAbsent(p.uuid(), (UUID id) -> new Charge());
    if (now - charge.lastMined > fadeTicks()) {
      charge.momentum = 0D;
      charge.glinted = false;
    }
    charge.momentum = Math.min(cap, charge.momentum + weight);
    charge.lastMined = now;
    charge.block = block.type();
    if (!charge.glinted && charge.momentum >= cap * c.glintShare) {
      charge.glinted = true;
      glint(p, charge.block);
    }
  }

  private void glint(PlayerRef p, Id block) {
    Loc hand = p.location().add(0D, p.height() * 0.6D, 0D);
    cue(hand, new FxCue(PickaxesDeclarations.CUE_ROCKHAMMER, FxArgs.builder().integer("phase", PHASE_CHARGED)
            .id("block", block).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .dustBurst(SkillMaterial.PICKAXE_STONE, 6, 0.3D, 0.7F)
            .sound(CHARGE_HUM, 0.4F, 1.4F));
  }

  private long fadeTicks() {
    return Math.max(1L, getConfig().fadeMillis / MILLIS_PER_TICK);
  }

  /** The momentum the player carries now; a stretch without mining past the fade empties it. */
  double momentum(PlayerRef p) {
    Charge charge = charges.get(p.uuid());
    if (charge == null) {
      return 0D;
    }
    if (AdaptApi.clock().tick() - charge.lastMined > fadeTicks()) {
      charges.remove(p.uuid(), charge);
      return 0D;
    }
    return charge.momentum;
  }

  /** Paper and the mod loaders: raise the fall before vanilla scores the mace hit. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PrePlayerAttackEntityEvent e) {
    if (e.willAttack() && e.attacked() instanceof LivingRef target) {
      request(e.player(), target);
    }
  }

  /** Spigot posts no pre-attack event: MaceSmash adds the missing smash to this hit at HIGH instead. */
  @Handle(priority = EventPriority.LOW)
  public void on(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.cause() == DamageCause.ENTITY_ATTACK && e.damager() instanceof PlayerRef p
        && e.entity() instanceof LivingRef target && armed.get(p.uuid()) == null) {
      request(p, target);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  @ReceiveCancelledEvents
  public void maceHit(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef p) || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    Armed release = armed.get(p.uuid());
    if (release == null || !release.target().equals(target.uuid())) {
      return;
    }
    armed.remove(p.uuid());
    if (!e.isCancelled()) {
      fire(p, target, target.location(), false, release);
    }
  }

  private void request(PlayerRef p, LivingRef target) {
    int level = getActiveLevel(p);
    Config c = getConfig();
    if (level <= 0 || !ItemKinds.isMace(p.inventory().mainHand()) || !p.isOnGround() || armed.containsKey(p.uuid())
        || !canDamageTarget(p, target) || !readyToFire(p)) {
      return;
    }
    double momentum = momentum(p);
    if (momentum < c.minimumMomentum) {
      return;
    }
    double blocks = momentum / c.momentumPerBlock;
    if (target instanceof PlayerRef) {
      blocks = Math.min(blocks, c.playerCapBlocks);
    }
    Charge spent = charges.remove(p.uuid());
    if (MaceSmash.forceHeight(p, blocks)) {
      armed.put(p.uuid(), new Armed(target.uuid(), blocks, spent == null ? STONE : spent.block));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    Armed release = context(Armed.class);
    if (release == null || target == null) {
      return Outcome.MISSED;
    }
    double radius = Math.max(1D, target.width() * 2D);
    Id block = release.block();
    cue(target.location(), new FxCue(PickaxesDeclarations.CUE_ROCKHAMMER, FxArgs.builder()
            .integer("phase", PHASE_RELEASE).number("radius", radius)
            .id("block", block).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .dustRing(SkillMaterial.PICKAXE_STONE, radius, 12, 0.9F)
            .particle(Particles.blockCrack(target.world().blockAt(target.location()).relative(0, -1, 0).state()), 10, 0D,
                0.1D, 0D, radius * 0.5D, 0.1D)
            .sound(SMASH_HEAVY, 0.9F, 1F));
    HudStatus.cooldown(p, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  /** One momentum store: how much, when the last block broke and which block it was. */
  private static final class Charge {
    double momentum;
    long lastMined;
    Id block = STONE;
    boolean glinted;
  }

  /** A release waiting for its mace hit: the creature, the smash height in blocks and the last block mined. */
  record Armed(UUID target, double blocks, Id block) {
  }

  @ConfigDescription("Natural blocks you mine store momentum; your next grounded mace hit spends it as a smash from a height.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most momentum stored at levels 1, 2 and 3.", impact = "Higher values allow a taller smash.")
    double[] capByLevel = {24D, 32D, 40D};
    @ConfigDoc(value = "Share of a block's momentum a bore or vein break adds.", impact = "Higher values fill the store faster from bores.")
    double bonusBreakWeight = 0.25D;
    @ConfigDoc(value = "Momentum that counts as one block of smash height.", impact = "Lower values turn the same momentum into a taller smash.")
    double momentumPerBlock = 4D;
    @ConfigDoc(value = "Least momentum a release needs.", impact = "Higher values need a longer stretch of mining first.")
    double minimumMomentum = 8D;
    @ConfigDoc(value = "Tallest smash, in blocks, against another player.", impact = "Higher values hit players harder.")
    double playerCapBlocks = 4D;
    @ConfigDoc(value = "Milliseconds without mining before the momentum is gone.", impact = "Higher values keep the charge through longer pauses.")
    long fadeMillis = 20_000L;
    @ConfigDoc(value = "Share of the cap at which the mace glints and hums.", impact = "Lower values show the charge earlier.")
    double glintShare = 0.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 4_000L, 4_000L};
    }
  }
}
