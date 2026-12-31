package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeBore;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.CritMarks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Swords leading Pickaxe, third ability: a critical sword or Pickblade hit stuns the creature and hits harder the more
 * Efficiency your best hotbar pickaxe has, and the natural rock right behind it breaks as that pickaxe would break it.
 */
public final class Shatter extends PairAbility<Shatter.Config> {
  private static final Id EFFICIENCY = Id.minecraft("efficiency");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int HOTBAR = 9;
  private final Map<UUID, Map<UUID, Long>> gates = playerState();

  public Shatter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
  }

  /** The critical hit that is being shattered. */
  private record Crit(EntityDamageByEntityEvent hit, LivingRef target) {
  }

  /** The best hotbar pickaxe and the slot it sits in. */
  private record Pick(int slot, ItemRef item, int efficiency) {
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 1);
    statLore(v, Format.pc(getConfig().perEfficiency, 0), 2);
    statLore(v, Format.duration(getConfig().stunTicks * 50L, 1), 3);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.damage() <= 0D || !(e.damager() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || !CritMarks.isCritical(e)) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || gated(player, combat.target())) {
      return;
    }
    fire(player, combat.target(), combat.target().location(), false, new Crit(e, combat.target()));
  }

  @Override
  public Outcome run(BlockUse use) {
    Crit crit = context(Crit.class);
    if (crit == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    LivingRef target = crit.target();
    Config config = getConfig();
    Pick pick = pick(player.inventory());
    int efficiency = pick == null ? 0 : pick.efficiency();
    crit.hit().setDamage(crit.hit().damage() * (1D + byLevel(config.bonusByLevel, use.level())
        + config.perEfficiency * efficiency));
    gates.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>())
        .put(target.uuid(), AdaptApi.clock().millis());
    boolean stunned = stun(player, target);
    int broken = pick == null ? 0 : breakWall(player, target, pick);
    addStat(player, "swords.shatter.hits", 1);
    Loc at = FxAnchors.contact(target, player.location());
    cue(at, new FxCue(SwordsPairCues.SHATTER, FxArgs.builder().flag("stun", stunned).integer("wall", broken)
        .vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
            .burst(Particles.CRIT, 8, 0.3D)
            .sound(Sounds.BLOCK_ANVIL_LAND, 0.25F, 1.8F));
    return Outcome.QUIET;
  }

  private boolean gated(PlayerRef player, LivingRef target) {
    Map<UUID, Long> seen = gates.get(player.uuid());
    if (seen == null) {
      return false;
    }
    long now = AdaptApi.clock().millis();
    seen.values().removeIf((Long at) -> now - at > getConfig().perTargetMillis);
    return seen.containsKey(target.uuid());
  }

  /** Stuns a creature; a player only slows. True when a creature was held. */
  private boolean stun(PlayerRef player, LivingRef target) {
    Config config = getConfig();
    if (target instanceof PlayerRef) {
      target.addEffect(EffectInstance.of(SLOWNESS, config.playerSlowTicks, config.playerSlowAmplifier));
      return false;
    }
    if (!Roots.apply(this, target, config.stunTicks, player, 0D)) {
      return false;
    }
    target.addEffect(EffectInstance.of(SLOWNESS, config.stunTicks, config.stunSlowAmplifier));
    Roots.daze(this, target, config.stunTicks, player);
    if (target instanceof MobRef mob) {
      mob.delayAttack(config.stunTicks);
    }
    return true;
  }

  /** Breaks the natural rock column right behind the creature with the pickaxe; returns the blocks broken. */
  private int breakWall(PlayerRef player, LivingRef target, Pick pick) {
    Loc from = player.location();
    Loc at = target.location();
    double dx = at.x() - from.x();
    double dz = at.z() - from.z();
    double length = Math.sqrt(dx * dx + dz * dz);
    if (length < 1.0E-6D) {
      return 0;
    }
    WorldRef world = at.world();
    int feet = at.blockY();
    List<BlockRef> column = new ArrayList<>();
    for (double reach : getConfig().wallReaches) {
      int x = (int) Math.floor(at.x() + dx / length * reach);
      int z = (int) Math.floor(at.z() + dz / length * reach);
      for (int y = feet; y <= feet + 1; y++) {
        BlockRef block = world.blockAt(x, y, z);
        if (rock(block)) {
          column.add(block);
        }
      }
      if (!column.isEmpty()) {
        break;
      }
    }
    int broken = 0;
    for (BlockRef block : column) {
      if (!BonusBreaks.canCharge(pick.item(), getConfig().durabilityPerBlock) || !canBlockBreak(player, block.location())
          || !reachable(block)) {
        break;
      }
      if (BonusBreaks.breakBlockWith(player, block, pick.item(), getConfig().durabilityPerBlock, BonusBreaks.Drops.WORLD)) {
        broken++;
      }
    }
    if (broken > 0) {
      player.inventory().setItem(pick.slot(), pick.item());
    }
    return broken;
  }

  private static boolean reachable(BlockRef block) {
    return !AdaptApi.scheduler().isRegionized() || AdaptApi.scheduler().owns(block.location());
  }

  /** Natural stone, deepslate or ore; never placed blocks, obsidian, bedrock or spawners. */
  private static boolean rock(BlockRef block) {
    Id type = block.type();
    boolean stone = PickaxeBore.STONE.contains(type) && !type.path().contains("cobble");
    return (stone || PickaxeVein.isOre(type)) && !Mutations.farmed(block);
  }

  private @Nullable Pick pick(PlayerInventoryRef inventory) {
    Pick best = null;
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = inventory.item(slot);
      if (!ItemKinds.isPickaxe(item)) {
        continue;
      }
      int level = item.enchantments().getOrDefault(EFFICIENCY, 0);
      if (best == null || level > best.efficiency()) {
        best = new Pick(slot, item, level);
      }
    }
    return best;
  }

  @ConfigDescription("A critical sword or Pickblade hit stuns the creature, hits harder with pickaxe Efficiency and breaks the rock behind it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra damage of the critical hit at levels 1, 2 and 3, as a share.", impact = "Higher values make the shattering hit harder.")
    double[] bonusByLevel = {0.4D, 0.6D, 0.8D};
    @ConfigDoc(value = "Extra damage share per Efficiency level of your best hotbar pickaxe.", impact = "Higher values reward a better pickaxe more.")
    double perEfficiency = 0.1D;
    @ConfigDoc(value = "Ticks a creature is stunned: held in place, unable to attack.", impact = "Higher values hold creatures longer.")
    int stunTicks = 20;
    @ConfigDoc(value = "Slowness amplifier a stunned creature also carries, 4 being Slowness V.", impact = "Higher values show a stronger slowness icon; the hold itself is fixed.")
    int stunSlowAmplifier = 4;
    @ConfigDoc(value = "Ticks of slowness a hit player takes; players are never stunned.", impact = "Higher values slow rivals longer.")
    int playerSlowTicks = 10;
    @ConfigDoc(value = "Slowness amplifier a hit player takes, 2 being Slowness III.", impact = "Higher values slow rivals harder.")
    int playerSlowAmplifier = 2;
    @ConfigDoc(value = "Milliseconds before the same creature can be shattered again.", impact = "Higher values stop one creature being shattered often.")
    long perTargetMillis = 5_000L;
    @ConfigDoc(value = "Blocks behind the creature, nearest first, searched for natural rock to break.", impact = "Longer lists reach farther back.")
    double[] wallReaches = {0.6D, 1.0D, 1.5D};
    @ConfigDoc(value = "Pickaxe durability spent per block broken.", impact = "Higher values wear the pickaxe faster.")
    int durabilityPerBlock = 1;
  }
}
