package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Ranged leading Axes, third ability: a fully drawn arrow into a natural tree fells all of it as Timberfall does. The
 * wood flies back to the archer and the best axe on the hotbar pays the wear as if it had cut.
 */
public final class FellingArrow extends PairAbility<FellingArrow.Config> {
  private static final int HOTBAR = 9;
  private static final ProjectileMemo<Boolean> FULL = ProjectileMemo.create();

  public FellingArrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, getConfig().maxRange, 1);
    statLore(v, Format.duration(cooldownMillis(level), 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player != null && ArrowShots.fullDraw(e) && getActiveLevel(player) > 0) {
      FULL.set(ArrowShots.arrow(e), true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = ArrowShots.blockArcher(e, getConfig().projectiles);
    if (player == null || !FULL.has(e.projectile()) || !log(e.hitBlock().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    FULL.remove(e.projectile());
    if (player.location().position().distance(e.hitBlock().center().position()) > getConfig().maxRange) {
      return;
    }
    fire(player, null, e.hitBlock().center(), Mutations.farmed(e.hitBlock()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    Timberfall timberfall = PairAbility.owned(Timberfall.ID, Timberfall.class);
    PlayerRef player = use.player();
    if (e == null || timberfall == null || !timberfall.isEnabled() || bestAxe(player) < 0) {
      return Outcome.MISSED;
    }
    BlockRef struck = e.hitBlock();
    Loc from = struck.center();
    BlockRef base = struck;
    for (int i = 0; i < getConfig().maxTrunk && base.relative(BlockFace.DOWN).type().equals(struck.type()); i++) {
      base = base.relative(BlockFace.DOWN);
    }
    Id wood = struck.type();
    if (!timberfall.fell(player, base, (List<ItemRef> drops) -> collect(player, from, drops))) {
      return Outcome.MISSED;
    }
    cue(from, new FxCue(RangedPairCues.FELLING_ARROW, FxArgs.builder().id("log", wood).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
            .particle(Particles.blockCrack(struck.state()), 12, 0D, 0D, 0D, 0.35D, 0.1D)
            .sound(Sounds.BLOCK_WOOD_BREAK, 0.8F, 0.8F));
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  /** Brings a fell's drops to the archer and wears the best hotbar axe for each log among them. */
  private void collect(PlayerRef player, Loc from, List<ItemRef> drops) {
    if (!player.isOnline()) {
      return;
    }
    int logs = 0;
    for (ItemRef drop : drops) {
      if (drop == null || drop.isEmpty()) {
        continue;
      }
      if (ItemKinds.isLog(drop)) {
        logs += drop.amount();
      }
      ArrowShots.flyHome(drop, from, player);
      for (ItemRef leftover : player.inventory().addItem(drop)) {
        player.world().dropItemNaturally(player.location().position(), leftover);
      }
    }
    wear(player, logs * getConfig().wearPerLog);
  }

  /** The hotbar slot of the axe with the most durability left, else -1. */
  static int bestAxe(PlayerRef player) {
    int best = -1;
    int left = -1;
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = player.inventory().item(slot);
      if (item == null || item.isEmpty() || !ItemKinds.isAxe(item)) {
        continue;
      }
      int remaining = item.maxDamage() <= 0 || item.isUnbreakable() ? Integer.MAX_VALUE : item.maxDamage() - item.damage();
      if (remaining > left) {
        best = slot;
        left = remaining;
      }
    }
    return best;
  }

  private void wear(PlayerRef player, int amount) {
    int slot = bestAxe(player);
    PlayerInventoryRef inventory = player.inventory();
    ItemRef axe = slot < 0 ? null : inventory.item(slot);
    if (axe == null || amount <= 0 || axe.isUnbreakable() || axe.maxDamage() <= 0) {
      return;
    }
    int damage = axe.damage() + amount;
    if (damage >= axe.maxDamage()) {
      inventory.clear(slot);
      return;
    }
    axe.setDamage(damage);
    inventory.setItem(slot, axe);
  }

  private static boolean log(Id type) {
    return ItemKinds.isLog(type) && !type.path().startsWith("stripped_");
  }

  @ConfigDescription("A fully drawn arrow into a natural tree fells all of it as Timberfall does and brings the wood to you. Your best hotbar axe pays the wear.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Blocks between you and the struck trunk the arrow can fell from.", impact = "Higher values fell trees from farther away.")
    int maxRange = 48;
    @ConfigDoc(value = "Most trunk blocks searched below the struck block to find the foot of the tree.", impact = "Higher values reach the foot of taller trees.")
    int maxTrunk = 32;
    @ConfigDoc(value = "Axe durability spent for each log felled.", impact = "Higher values wear the axe faster.")
    int wearPerLog = 1;

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 3_000L, 2_000L};
    }
  }
}
