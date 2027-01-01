package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Swords leading Architect, second ability: while you hold a sword, a heavy hit crumbles one plain building block from
 * your inventory and loses part of its damage, and the soaked hit does not break Tempest Flow.
 */
public final class LoadBearing extends PairAbility<LoadBearing.Config> {
  private static final Set<DamageCause> UNSOAKED = Set.of(DamageCause.FALL, DamageCause.VOID, DamageCause.STARVATION);

  private final Map<UUID, Long> creatureReady = playerState();
  private final Map<UUID, Long> playerReady = playerState();

  public LoadBearing(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cracked_stone_bricks"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().reductionByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().reductionByLevel, level) * getConfig().playerFactor, 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().intervalMillisByLevel, level), 1), 3);
    statLore(v, Format.f(getConfig().minDamage, 0), 4);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || UNSOAKED.contains(e.cause())
        || e.finalDamage() < getConfig().minDamage) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || !SwordsKit.isSword(player.inventory().mainHand()) || spendable(player) == null) {
      return;
    }
    boolean byPlayer = attacker(e) instanceof PlayerRef;
    long now = System.currentTimeMillis();
    if (now < (byPlayer ? playerReady : creatureReady).getOrDefault(player.uuid(), 0L)) {
      return;
    }
    fire(player, attacker(e), player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    ItemRef block = spendable(player);
    if (e == null || block == null || !spend(player, block)) {
      return Outcome.MISSED;
    }
    boolean byPlayer = attacker(e) instanceof PlayerRef;
    double cut = byLevel(getConfig().reductionByLevel, use.level()) * (byPlayer ? getConfig().playerFactor : 1D);
    e.setDamage(e.damage() * (1D - cut));
    long now = System.currentTimeMillis();
    long interval = byPlayer ? getConfig().playerIntervalMillis : byLevel(getConfig().intervalMillisByLevel, use.level());
    (byPlayer ? playerReady : creatureReady).put(player.uuid(), now + interval);
    TempestFlow flow = SwordsKit.tempestFlow(player);
    if (flow != null) {
      flow.protect(player.uuid(), now + getConfig().flowGraceMillis);
    }
    HudStatus.cooldown(player, this, interval);
    show(player, block.type());
    return Outcome.QUIET;
  }

  private void show(PlayerRef player, Id block) {
    Loc chest = player.location().add(0D, getConfig().chestHeight, 0D);
    cue(chest, new FxCue(SwordsDeclarations.CUE_LOAD_BEARING, FxArgs.builder().id("block", block).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(block)), 10, 0D, 0D, 0D, 0.3D, 0D)
            .sound(Sounds.BLOCK_STONE_BREAK, 0.4F, 1.1F));
    SwordsPack.card(this, chest, player, PackLook.FRAGMENT, SkillMaterial.ARCHITECT_MORTAR, 0.6D, 6);
  }

  /** The first plain building block the player may spend, valuables kept; null when there is none. */
  @Nullable ItemRef spendable(PlayerRef player) {
    PlayerInventoryRef inventory = player.inventory();
    List<ItemRef> found = new ArrayList<>(inventory.contents());
    found.add(inventory.offHand());
    for (ItemRef item : found) {
      if (item != null && !item.isEmpty() && ArchitectBrickbat.throwable(item) && !kept(item.type())) {
        return item;
      }
    }
    return null;
  }

  private static boolean spend(PlayerRef player, ItemRef block) {
    PlayerInventoryRef inventory = player.inventory();
    if (inventory.removeSimilar(block.copyWithAmount(1), 1) > 0) {
      return true;
    }
    ItemRef offHand = inventory.offHand();
    if (offHand == null || offHand.isEmpty() || !offHand.isSimilar(block)) {
      return false;
    }
    inventory.setOffHand(offHand.amount() > 1 ? offHand.copyWithAmount(offHand.amount() - 1)
        : AdaptApi.platform().host().items().empty());
    return true;
  }

  /** A valuable block never spent: listed outright or ending in a listed suffix. */
  boolean kept(Id type) {
    String id = type.toString();
    if (getConfig().keptBlocks.contains(id)) {
      return true;
    }
    for (String suffix : getConfig().keptSuffixes) {
      if (type.path().endsWith(suffix)) {
        return true;
      }
    }
    return false;
  }

  private static @Nullable LivingRef attacker(EntityDamageEvent e) {
    return e instanceof EntityDamageByEntityEvent hit ? DuelHelpers.attacker(hit) : null;
  }

  @ConfigDescription("While you hold a sword, a heavy hit crumbles one building block from your inventory and loses part of its damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Least damage after armor a hit must deal to be soaked.", impact = "Higher values save the stock for heavier blows.")
    double minDamage = 3D;
    @ConfigDoc(value = "Share of a creature's hit removed at levels 1, 2 and 3.", impact = "Higher values soak more of each blow.")
    double[] reductionByLevel = {0.3D, 0.4D, 0.5D};
    @ConfigDoc(value = "Share of the cut that applies when a player hits you.", impact = "Higher values make the soak stronger in PvP.")
    double playerFactor = 0.5D;
    @ConfigDoc(value = "Milliseconds between soaks against creatures at levels 1, 2 and 3.", impact = "Lower values soak more often.")
    long[] intervalMillisByLevel = {2_000L, 1_500L, 1_000L};
    @ConfigDoc(value = "Milliseconds between soaks against players.", impact = "Lower values soak player hits more often.")
    long playerIntervalMillis = 3_000L;
    @ConfigDoc(value = "Milliseconds after a soak in which damage does not break Tempest Flow, about one tick.", impact = "Higher values forgive hits that land together.")
    long flowGraceMillis = 50L;
    @ConfigDoc(value = "Height above your feet of the crumble effect.", impact = "Higher values draw it higher on the body.")
    double chestHeight = 1.1D;
    @ConfigDoc(value = "Block ids never spent.", impact = "Add ids to keep more valuables out of the soak.")
    List<String> keptBlocks = new ArrayList<>(List.of("minecraft:diamond_block", "minecraft:emerald_block",
        "minecraft:gold_block", "minecraft:iron_block", "minecraft:netherite_block", "minecraft:lapis_block",
        "minecraft:redstone_block", "minecraft:coal_block", "minecraft:copper_block", "minecraft:amethyst_block",
        "minecraft:ancient_debris", "minecraft:spawner", "minecraft:beacon", "minecraft:shulker_box",
        "minecraft:budding_amethyst", "minecraft:crying_obsidian", "minecraft:respawn_anchor"));
    @ConfigDoc(value = "Block id endings never spent, such as ores and raw ore blocks.", impact = "Add endings to keep whole families out of the soak.")
    List<String> keptSuffixes = new ArrayList<>(List.of("_ore", "_shulker_box", "raw_iron_block", "raw_gold_block",
        "raw_copper_block"));
  }
}
