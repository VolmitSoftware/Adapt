package art.arcane.adapt.content.adaptation.pickaxe.upgraded;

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
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeHardening;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxePact;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeRepair;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Unbreakable Pact, Repair Rhythm and Stone Skin fused: the pickaxe stops at its last durability point, mined blocks
 * repair it, and mining builds resistance. Only the swung block counts: placed blocks and the extra blocks a vein or a
 * bore breaks neither repair the pickaxe nor build resistance.
 */
public class EternalPick extends SkillUpgrade<EternalPick.Config> {
  public static final Id ID = Id.adapt("pickaxe/upgrade/eternal_pick");

  static final long MEND_GAP_TICKS = 40L;
  private final Map<UUID, Long> lastMend = playerState();
  private final Map<UUID, Boolean> keepOnce = playerState();
  private final PickaxeRepair repair = new PickaxeRepair(playerState(), this::repaired);
  public final PickaxeHardening hardening = new PickaxeHardening(this, playerState());

  public EternalPick() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("netherite_pickaxe"));
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getRepairChance(level), 0), 1);
    statLore(v, getConfig().restorePerRepair, 2);
    statLore(v, getTierCap(level), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    ItemRef hand = player.inventory().mainHand();
    BlockRef block = e.block();
    if (!ItemKinds.isPickaxe(hand) || !block.isPreferredTool(hand) || PickaxeHardening.ignores(player, block)) {
      return;
    }

    BlockActionContext context = resolveBlockBreakContext(player, block.location());
    if (context == null) {
      return;
    }

    int level = context.level();
    if (hand.damage() > 0 && ThreadLocalRandom.current().nextDouble() < getRepairChance(level)) {
      repair.queue(player, hand, Math.max(1, getConfig().restorePerRepair), block);
    }

    PickaxeHardening.Step step = hardening.harden(player, getTierCap(level), getConfig().blocksPerStack,
        getConfig().stackDurationMs, getConfig().effectDurationTicks);
    if (step.reachedCap()) {
      cue(player, MutationCue.BOON);
    }
  }

  /**
   * Adds one Stone Skin stack to the player, as mining a full stack's worth of blocks does, never past {@code tierCap}
   * or the upgrade's own cap, lasting {@code extraMillis} longer than a mined one; false without this upgrade.
   */
  public boolean hardenStack(PlayerRef player, int tierCap, long extraMillis) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return false;
    }
    int cap = Math.min(Math.max(1, tierCap), getTierCap(level));
    long duration = getConfig().stackDurationMs + Math.max(0L, extraMillis);
    for (int block = 0; block < Math.max(1, getConfig().blocksPerStack); block++) {
      hardening.harden(player, cap, getConfig().blocksPerStack, duration, getConfig().effectDurationTicks);
    }
    return true;
  }

  /** Adds {@code stacks} mined-block stacks up to the upgrade's cap; returns the live stacks, 0 without this upgrade. */
  public int addStacks(PlayerRef player, int stacks) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return 0;
    }
    for (int i = 0; i < stacks; i++) {
      hardening.harden(player, getTierCap(level), getConfig().blocksPerStack, getConfig().stackDurationMs,
          getConfig().effectDurationTicks);
    }
    return hardening.stacks(player);
  }

  /** The player's live Stone Skin tier from this upgrade's stacks, 0 to the tier cap. */
  public int tier(PlayerRef player) {
    return hardening.tier(player);
  }

  /** The next {@link #spend} for the player keeps the stacks instead, once. */
  public void keepStacksOnce(PlayerRef player) {
    keepOnce.put(player.uuid(), Boolean.TRUE);
  }

  /**
   * Clears the player's stacks, as a pair that spends Stone Skin does; false when a {@link #keepStacksOnce} flag took
   * the spend instead.
   */
  public boolean spend(PlayerRef player) {
    if (keepOnce.remove(player.uuid()) != null) {
      return false;
    }
    hardening.clear(player);
    return true;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerItemDamageEvent e) {
    repair.onItemDamage(e);
    PlayerRef player = e.player();
    if (e.isCancelled() || !ItemKinds.isPickaxe(e.item()) || getActiveLevel(player) <= 0) {
      return;
    }

    if (PickaxePact.spare(e)) {
      addStat(player, "pickaxe.eternal-pick.saves", 1);
      Vec3 hand = FxAnchors.handOffset(player, Hand.MAIN_HAND);
      TradeLooks.frameRig(this, player.location().add(hand), Vec3.UP, TradeLooks.Frame.BAND, 0.35D, 0.8D, 0D, 10, null,
          FxKind.AESTHETIC, player);
      cue(player, new FxCue(PickaxesDeclarations.CUE_PACT_SNAP, FxArgs.builder().flag("eternal", true)
              .vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback.particle(Particles.CRIT, 6, hand.x(), hand.y(), hand.z(), 0.3D, 0.1D)
              .chord(Sounds.BLOCK_CHAIN_PLACE, 0.5F, 1.0F, Sounds.BLOCK_ANVIL_LAND, 0.25F, 1.6F));
    }
  }

  /** A mining repair landed: counts it, and now and then draws grit from the mined block into the pick head. */
  private void repaired(PlayerRef player, int restored, BlockRef block) {
    addStat(player, "pickaxe.eternal-pick.durability-restored", restored);
    long now = AdaptApi.platform().host().currentTick();
    Long last = lastMend.get(player.uuid());
    if (last != null && now - last < MEND_GAP_TICKS) {
      return;
    }
    lastMend.put(player.uuid(), now);
    Vec3 hand = FxAnchors.handOffset(player, Hand.MAIN_HAND);
    BlockStateRef state = block.state();
    cue(player, new FxCue(PickaxesDeclarations.CUE_ETERNAL_MEND, FxArgs.builder().vector("from", block.center().position())
            .id("block", block.type()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(Particles.blockCrack(state), 2, hand.x(), hand.y(), hand.z(), 0.08D, 0.02D));
  }

  double getRepairChance(int level) {
    return Math.min(1D, getConfig().repairChanceBase + (level * getConfig().repairChancePerLevel));
  }

  int getTierCap(int level) {
    return Math.max(1, Math.min(level, getConfig().maxAmplifier + 1));
  }

  @ConfigDescription("The pickaxe never breaks, mining repairs it, and mining builds resistance.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Chance per mined block to repair the pickaxe, before level scaling.", impact = "Higher values repair more often.")
    double repairChanceBase = 0.25;
    @ConfigDoc(value = "Repair chance added per level.", impact = "Higher values reward higher levels more.")
    double repairChancePerLevel = 0.15;
    @ConfigDoc(value = "Durability restored by each repair.", impact = "Higher values restore more per repair.")
    int restorePerRepair = 2;
    @ConfigDoc(value = "Blocks mined for each resistance tier.", impact = "Higher values make tiers slower to build.")
    int blocksPerStack = 4;
    @ConfigDoc(value = "How long built stacks last without mining, in milliseconds.", impact = "Higher values keep stacks between breaks.")
    long stackDurationMs = 6000;
    @ConfigDoc(value = "Duration of the resistance after each block, in ticks.", impact = "Higher values keep resistance longer after mining stops.")
    int effectDurationTicks = 80;
    @ConfigDoc(value = "Highest resistance amplifier the stacks reach.", impact = "Higher values allow stronger resistance at the top level.")
    int maxAmplifier = 2;
  }
}
