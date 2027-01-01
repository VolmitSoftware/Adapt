package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeBore;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeDeepCore;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeHardening;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Blocking leading Pickaxe, first ability: every natural rock block swung out with a pickaxe loads the shield with a
 * rubble, and a loaded raised shield also stops creatures' hits from the sides and behind and pays its own wear in
 * rubble.
 */
public final class RubbleGuard extends PairAbility<RubbleGuard.Config> {
  private static final Set<Id> ROCK = rock();
  private static final Set<DamageCause> GUARDED = EnumSet.of(DamageCause.ENTITY_ATTACK, DamageCause.ENTITY_SWEEP_ATTACK,
      DamageCause.PROJECTILE);
  private static final int STAGE_CHIP = 0;
  private static final int STAGE_BLOCK = 1;
  private static final int STAGE_WEAR = 2;
  private final MutationStore.PlayerSlot<Integer> rubble = MutationStore.player(this, "rubble", DataCodecs.INT, 8);

  public RubbleGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobbled_deepslate"));
  }

  /** The live Rubble Guard of the Blocking and Pickaxe pair, or null. */
  static @Nullable RubbleGuard of(MutationSlot sibling) {
    return owned(Signature.id(new MutationSlot(sibling.pair(), AbilitySlot.FIRST)), RubbleGuard.class);
  }

  /** Natural stone, deepslate, netherrack, end stone or ore. */
  static boolean rock(Id type) {
    return ROCK.contains(type) || PickaxeVein.isOre(type);
  }

  /** A rock block the player swung at with a pickaxe that no one placed and no bore or vein broke for them. */
  static boolean minedRock(PlayerRef p, BlockRef block) {
    return ItemKinds.isPickaxe(p.inventory().mainHand()) && rock(block.type()) && !XpProvenance.wasPlaced(block)
        && !PickaxeHardening.ignores(p, block);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, Format.f(byLevel(c.capByLevel, level), 0), 1);
    statLore(v, Format.f(c.damagePerRubble, 0), 2);
    statLore(v, Format.pc(c.playerSideShare, 0), 3);
  }

  /** Rubble the player's shield holds now. */
  public int rubble(PlayerRef p) {
    Integer held = rubble.get(p);
    return held == null ? 0 : Math.max(0, held);
  }

  /** Takes up to {@code most} rubble from the player; the amount taken. */
  public int spend(PlayerRef p, int most) {
    int held = rubble(p);
    int taken = Math.min(held, Math.max(0, most));
    if (taken > 0) {
      store(p, held - taken);
    }
    return taken;
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void mined(BlockBreakEvent e) {
    PlayerRef p = e.player();
    BlockRef block = e.block();
    int level = getActiveLevel(p);
    if (level <= 0 || !usable() || !requirementsMet(p) || !minedRock(p, block)) {
      return;
    }
    int cap = byLevel(getConfig().capByLevel, level);
    int held = rubble(p);
    if (held >= cap) {
      return;
    }
    store(p, held + 1);
    Vec3 toward = p.location().position().subtract(block.center().position()).withY(0D);
    GuardFx.cue(this, block.center(), BlockingDeclarations.CUE_RUBBLE_GUARD, args(STAGE_CHIP, block.type(), toward, held + 1, cap),
        FxPriority.AMBIENT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
            .particle(Particles.blockCrack(block.state()), 2, 0, 0.2D, 0.2D, 0.2D, 0.02D)
            .sound(Sounds.BLOCK_STONE_HIT, 0.3F, 1.2F));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void died(PlayerDeathEvent e) {
    if (rubble(e.player()) > 0) {
      store(e.player(), 0);
    }
  }

  /** A loaded raised shield stops creatures from the sides and behind, and halves players from there. */
  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void flank(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef p) || !p.isBlocking() || !GUARDED.contains(e.cause())
        || e.damage() <= 0D || getActiveLevel(p) <= 0 || rubble(p) <= 0) {
      return;
    }
    ItemRef shield = BlockingShields.preferred(p);
    EntityRef source = e.damager();
    if (!BlockingShields.isShield(shield) || source == null || p.hasCooldown(BlockingShields.SHIELD)
        || p.hasCooldown(shield.type()) || BlockingShields.inFront(p, source)) {
      return;
    }
    LivingRef attacker = BlockingParry.attacker(source);
    if (attacker != null) {
      fire(p, attacker, p.location(), false, e);
    }
  }

  /** While rubble lasts the shield's own wear is paid in rubble, a point per blocked hit. */
  @Handle(priority = EventPriority.HIGH)
  public void wear(PlayerItemDamageEvent e) {
    PlayerRef p = e.player();
    if (ShieldWear.shieldWear(e) && getActiveLevel(p) > 0 && rubble(p) > 0) {
      fire(p, null, p.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    PlayerItemDamageEvent worn = context(PlayerItemDamageEvent.class);
    if (worn != null) {
      if (spend(p, 1) <= 0) {
        return Outcome.MISSED;
      }
      worn.setDamage(0);
      show(p, STAGE_WEAR, null, use.level());
      return Outcome.QUIET;
    }
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    if (hit == null || hit.isCancelled() || !(use.target() instanceof LivingRef attacker)) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    double damage = hit.damage();
    double stoppable = attacker instanceof PlayerRef ? damage * c.playerSideShare : damage;
    double stopped = Math.min(stoppable, rubble(p) * c.damagePerRubble);
    spend(p, Math.max(1, (int) Math.ceil(stopped / c.damagePerRubble)));
    if (stopped >= damage) {
      hit.setCancelled(true);
      MirrorGuard.notifyBlocked(p, hit);
      if (!Mutations.farmed(p, attacker)) {
        ShieldAbility.creditBlock(p, attacker, hit);
      }
    } else {
      hit.setDamage(damage - stopped);
    }
    addStat(p, "blocking.rubble-guard.flank-blocks", 1);
    show(p, STAGE_BLOCK, hit.damager().location().position().subtract(p.location().position()).withY(0D), use.level());
    return Outcome.QUIET;
  }

  private void show(PlayerRef p, int stage, @Nullable Vec3 toward, int level) {
    int cap = byLevel(getConfig().capByLevel, level);
    Vec3 facing = toward == null ? p.location().direction().withY(0D) : toward;
    boolean block = stage == STAGE_BLOCK;
    GuardFx.cue(this, p, BlockingDeclarations.CUE_RUBBLE_GUARD, args(stage, Id.minecraft("cobblestone"), facing, rubble(p), cap),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
            .particle(Particles.blockCrack(p.world().blockAt(p.location()).state()), block ? 8 : 3, 0, 1.0D, 0.3D, 0.3D, 0.05D)
            .sound(block ? Sounds.BLOCK_STONE_BREAK : Sounds.BLOCK_STONE_HIT, block ? 0.7F : 0.35F, block ? 0.9F : 1.3F));
  }

  private static FxArgs args(int stage, Id block, Vec3 toward, int held, int cap) {
    Vec3 flat = toward.lengthSquared() < 1.0E-6D ? toward : toward.normalize();
    return FxArgs.builder().integer("stage", stage).id("block", block).vector("direction", flat)
        .number("fill", cap <= 0 ? 0D : Math.min(1D, held / (double) cap)).build();
  }

  private void store(PlayerRef p, int amount) {
    rubble.set(p, amount <= 0 ? null : amount);
    HudStatus.charges(p.uuid(), this, Math.max(0, amount), byLevel(getConfig().capByLevel, Math.max(1, getActiveLevel(p))));
  }

  private static Set<Id> rock() {
    Set<Id> rock = new HashSet<>(PickaxeBore.STONE);
    rock.addAll(PickaxeDeepCore.DEEPSLATE_BLOCKS);
    for (String name : List.of("netherrack", "end_stone", "blackstone", "basalt", "smooth_basalt", "gilded_blackstone")) {
      rock.add(Id.minecraft(name));
    }
    return Set.copyOf(rock);
  }

  @ConfigDescription("Mining natural rock with a pickaxe loads the shield with rubble that blocks creatures from the sides and behind and pays shield wear.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most rubble the shield holds at levels 1, 2 and 3.", impact = "Higher values guard longer between mining trips.")
    int[] capByLevel = {32, 48, 64};
    @ConfigDoc(value = "Damage one rubble stops from the sides or behind.", impact = "Higher values make rubble last longer in a fight.")
    double damagePerRubble = 2D;
    @ConfigDoc(value = "Share of a player's side or rear hit the rubble stops.", impact = "Higher values guard better against players.")
    double playerSideShare = 0.5D;
  }
}
