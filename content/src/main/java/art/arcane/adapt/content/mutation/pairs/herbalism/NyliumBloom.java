package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.Aim;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismSporeBloom;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.HerbalismDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockHit;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/**
 * Herbalism leading Nether, second ability: sneak-using a crimson or warped fungus on netherrack blooms nylium outward,
 * the way Spore Bloom spreads mycelium on dirt.
 */
public final class NyliumBloom extends PairAbility<NyliumBloom.Config> {
  private Subscription bloomKey = Subscription.NONE;

  private static final Id NETHERRACK = Id.minecraft("netherrack");
  private static final Id CRIMSON_FUNGUS = Id.minecraft("crimson_fungus");
  private static final Id WARPED_FUNGUS = Id.minecraft("warped_fungus");
  private static final int RING_TICKS = 2;

  public NyliumBloom(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crimson_nylium"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    bloomKey = BindingRoute.on(this, HerbalismDeclarations.NYLIUM_BLOOM, this::pressed);
  }

  @Override
  public void unregister() {
    bloomKey.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef clicked = e.clickedBlock();
    if (e.action() == InteractAction.RIGHT_CLICK_BLOCK && e.hand() == Hand.MAIN_HAND && clicked != null
        && player.isSneaking() && BindingRoute.vanilla(player, HerbalismDeclarations.NYLIUM_BLOOM) && bloom(player, clicked)) {
      e.setCancelled(true);
    }
  }

  private void pressed(PlayerRef player) {
    BlockHit hit = Aim.block(player);
    if (hit != null) {
      bloom(player, hit.block());
    }
  }

  private boolean bloom(PlayerRef player, BlockRef clicked) {
    if (!NETHERRACK.equals(clicked.type()) || getActiveLevel(player) <= 0
        || nylium(player.inventory().mainHand()) == null || HerbalismParts.level(HerbalismSporeBloom.ID, player) <= 0) {
      return false;
    }
    return fire(player, null, clicked.center(), false, clicked);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef center = context(BlockRef.class);
    PlayerRef player = use.player();
    ItemRef held = player.inventory().mainHand();
    Id surface = nylium(held);
    if (center == null || surface == null) {
      return Outcome.MISSED;
    }
    player.inventory().removeItem(held.type(), 1);
    int radius = (int) Math.round(byLevel(getConfig().radiusByLevel, use.level()));
    ring(player, center, surface, 0, radius, new int[]{0});
    cue(center.center().add(0D, 0.5D, 0D), new FxCue(Id.adapt("herbalism/nylium_bloom"), FxArgs.builder().number("radius", radius).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
            .particle(Particles.CRIMSON_SPORE, 12, 0, 0.5D, 0, 0.5D, 0.02D)
            .sound(Sounds.BLOCK_FUNGUS_PLACE, 0.6F, 0.7F));
    return Outcome.lasting(player, (radius + 1) * RING_TICKS);
  }

  private void ring(PlayerRef player, BlockRef center, Id surface, int step, int radius, int[] spread) {
    if (step > radius || spread[0] >= getConfig().maxBlocks || !player.isOnline()) {
      return;
    }
    for (int dx = -step; dx <= step; dx++) {
      for (int dz = -step; dz <= step; dz++) {
        if (Math.max(Math.abs(dx), Math.abs(dz)) != step || (dx * dx) + (dz * dz) > radius * radius) {
          continue;
        }
        for (int dy = -1; dy <= 1 && spread[0] < getConfig().maxBlocks; dy++) {
          BlockRef block = center.relative(dx, dy, dz);
          if (NETHERRACK.equals(block.type()) && block.relative(0, 1, 0).isAir()
              && HerbalismGrowthPulses.mayGrow(this, player, block)) {
            block.setType(surface, false);
            HerbalismSporeBloom.creep(this, player, block, surface);
            spread[0]++;
            break;
          }
        }
      }
    }
    AdaptApi.scheduler().runAt(center.location(), () -> ring(player, center, surface, step + 1, radius, spread), RING_TICKS);
  }

  private static @Nullable Id nylium(@Nullable ItemRef held) {
    if (held == null || held.isEmpty()) {
      return null;
    }
    if (CRIMSON_FUNGUS.equals(held.type())) {
      return Id.minecraft("crimson_nylium");
    }
    return WARPED_FUNGUS.equals(held.type()) ? Id.minecraft("warped_nylium") : null;
  }

  @ConfigDescription("Sneak-use a crimson or warped fungus on netherrack to bloom nylium outward.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of the bloom at levels 1, 2 and 3, in blocks.", impact = "Higher values cover more netherrack per fungus.")
    double[] radiusByLevel = {3D, 5D, 7D};
    @ConfigDoc(value = "Most netherrack blocks one bloom turns.", impact = "Lower values keep each bloom's work small.")
    int maxBlocks = 160;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 10_000L, 10_000L};
    }
  }
}
