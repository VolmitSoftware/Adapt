package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.architect.ArchitectFoundation;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.content.adaptation.architect.ArchitectFlyIns;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Pickaxe, second ability: Magic Foundation lays cobblestone or cobbled deepslate from your inventory
 * under you before its tinted glass, a real floor that costs none of the foundation's budget, up to a number per use.
 */
public final class CobbleFoundation extends PairAbility<CobbleFoundation.Config> {
  private static final List<Id> STONES = List.of(Id.minecraft("cobblestone"), Id.minecraft("cobbled_deepslate"));
  private final Map<UUID, Integer> laid = playerState();
  private Subscription resetKey = Subscription.NONE;

  public CobbleFoundation(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    resetKey = BindingRoute.on(this, ArchitectDeclarations.BIND_FOUNDATION, (PlayerRef player) -> laid.remove(player.uuid()));
  }

  @Override
  public void unregister() {
    resetKey.cancel();
    resetKey = Subscription.NONE;
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (e.isSneaking() && BindingRoute.vanilla(e.player(), ArchitectDeclarations.BIND_FOUNDATION)) {
      laid.remove(e.player().uuid());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!ArchitectFoundation.holding(player) || getActiveLevel(player) <= 0 || !Footing.using(player)
        || !Footing.under(player).isAir() || stone(player) == null) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int used = laid.getOrDefault(player.uuid(), 0);
    Id stone = stone(player);
    BlockRef under = Footing.under(player);
    if (stone == null || used >= byLevel(getConfig().blocksByLevel, use.level()) || !under.isAir()
        || !Footing.lay(this, player, under, stone)) {
      return Outcome.MISSED;
    }
    ArchitectFlyIns.toPlayer(AdaptApi.platform().host().items().create(stone, 1), player.location().add(0D, 1D, 0D), player);
    player.inventory().removeItem(stone, 1);
    laid.put(player.uuid(), used + 1);
    fx(under.center(), FxPriority.TRAIL, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_STONE_PLACE, 0.6F, 1.0F);
    return Outcome.INSTANT;
  }

  private static @Nullable Id stone(PlayerRef player) {
    for (Id stone : STONES) {
      if (player.inventory().contains(stone, 1)) {
        return stone;
      }
    }
    return null;
  }

  @ConfigDescription("Magic Foundation lays real cobblestone from your inventory before its glass.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most stone blocks laid per foundation use at levels 1, 2 and 3.", impact = "Higher values lay longer real floors.")
    int[] blocksByLevel = {8, 16, 32};
  }
}
