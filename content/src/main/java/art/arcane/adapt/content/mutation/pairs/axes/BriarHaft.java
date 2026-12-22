package art.arcane.adapt.content.mutation.pairs.axes;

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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeWood;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import java.util.ArrayList;
import java.util.List;

/**
 * Axes leading Herbalism, third ability: where a Worldsplitter throw lands, a ring of fully grown sweet berry bushes
 * sprouts on the soil round the impact for a few seconds. The bushes are temporary terrain: they drop nothing, cannot
 * be picked and are gone on expiry, chunk unload, shutdown or after a crash.
 */
public final class BriarHaft extends PairAbility<BriarHaft.Config> {
  private static final Id BUSH = Id.minecraft("sweet_berry_bush");
  private static final Id BUSH_PLACE = Id.minecraft("block.sweet_berry_bush.place");
  private static final String AGE = "age";
  private static final int RIPE = 3;
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "axes-herbalism-briar-haft");
  private final Subscription landings;

  public BriarHaft(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sweet_berries"));
    requires(Worldsplitter.ID);
    landings = Worldsplitter.onImpact(new Worldsplitter.ThrowListener() {
      @Override
      public void landed(PlayerRef owner, Loc impact, List<LivingRef> smashed) {
        if (isRuntimeRegistered() && getActiveLevel(owner) > 0 && impact.world() != null
            && impact.world().uid().equals(owner.world().uid())) {
          fire(owner, null, impact, false, new Landing(impact));
        }
      }
    });
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    landings.cancel();
    terrain.stop();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 1), 1);
    statLore(v, Format.duration(byLevel(getConfig().secondsByLevel, level) * 1000L, 0), 2);
  }

  /** The thorns are a weapon, not a harvest: picking them is refused. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (e.action() == InteractAction.RIGHT_CLICK_BLOCK && e.clickedBlock() != null && terrain.owns(e.clickedBlock())) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Landing landing = context(Landing.class);
    if (landing == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    double radius = byLevel(getConfig().radiusByLevel, level);
    Loc at = landing.at();
    BlockRef center = ground(at.world().blockAt(at.blockX(), at.blockY(), at.blockZ()));
    BlockStateRef sprout = AdaptApi.platform().host().items().blockState(BUSH);
    if (sprout == null || sprout.isAir()) {
      return Outcome.MISSED;
    }
    sprout = sprout.with(AGE, "1");
    List<TemporaryTerrain.BlockChange> changes = new ArrayList<>();
    for (BlockRef cell : cells(player, center, radius)) {
      changes.add(new TemporaryTerrain.BlockChange(cell, sprout));
    }
    int life = Math.max(1, byLevel(getConfig().secondsByLevel, level) * 20);
    TemporaryTerrain.Lease lease = changes.isEmpty() ? null
        : terrain.place(player, changes, life, new TemporaryTerrain.Rules(false, true, 0, false, true, null));
    if (lease == null) {
      return Outcome.MISSED;
    }
    Loc anchor = center.location().add(0.5D, 0D, 0.5D);
    int rise = Math.max(1, getConfig().riseTicks);
    for (int stage = 2; stage <= RIPE; stage++) {
      String age = String.valueOf(stage);
      AdaptApi.scheduler().runAt(anchor, () -> ripen(lease, age), (long) (stage - 1) * rise / (RIPE - 1));
    }
    AdaptApi.scheduler().runAt(anchor, () -> show(player, anchor, radius, true), Math.max(1, life - 1));
    show(player, anchor, radius, false);
    addStat(player, "axes.briar-haft.bushes", lease.cells().size());
    HudStatus.cooldown(player, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  /** Open cells over soil a bush can stand on, within {@code radius} of {@code center}, a few blocks up or down. */
  private List<BlockRef> cells(PlayerRef player, BlockRef center, double radius) {
    int reach = (int) Math.ceil(radius);
    int step = Math.max(0, getConfig().columnStep);
    List<LivingRef> spared = spared(player, center, radius);
    List<BlockRef> found = new ArrayList<>();
    for (int x = -reach; x <= reach; x++) {
      for (int z = -reach; z <= reach; z++) {
        if (x * x + z * z > radius * radius) {
          continue;
        }
        for (int y = step; y >= -step; y--) {
          BlockRef cell = center.relative(x, y, z);
          if (cell.isAir() && AxeWood.growsOn(BUSH, cell.relative(0, -1, 0).type())) {
            if (!near(cell, spared)) {
              found.add(cell);
            }
            break;
          }
        }
      }
    }
    return found;
  }

  /** The thrower and the players they may not hurt, whose cells stay clear of thorns. */
  private List<LivingRef> spared(PlayerRef player, BlockRef center, double radius) {
    List<LivingRef> spared = new ArrayList<>();
    spared.add(player);
    double reach = (radius + 2D) * (radius + 2D);
    for (PlayerRef other : center.world().players()) {
      if (!other.uuid().equals(player.uuid()) && other.location().distanceSquared(center.center()) <= reach
          && !canDamageTarget(player, other)) {
        spared.add(other);
      }
    }
    return spared;
  }

  private static boolean near(BlockRef cell, List<LivingRef> spared) {
    for (LivingRef other : spared) {
      Loc at = other.location();
      if (Math.abs(at.blockX() - cell.x()) <= 1 && Math.abs(at.blockZ() - cell.z()) <= 1
          && cell.y() >= at.blockY() - 1 && cell.y() <= at.blockY() + 2) {
        return true;
      }
    }
    return false;
  }

  /** Brings every bush still standing in {@code lease} to {@code age}. */
  private void ripen(TemporaryTerrain.Lease lease, String age) {
    if (!lease.live()) {
      return;
    }
    for (BlockRef cell : lease.cells()) {
      if (terrain.owns(cell) && cell.type().equals(BUSH) && AdaptApi.scheduler().owns(cell.location())) {
        cell.setState(cell.state().with(AGE, age), false);
      }
    }
  }

  /** The first open cell at or above solid ground at {@code start}, within the ground reach up or down. */
  private BlockRef ground(BlockRef start) {
    int reach = Math.max(1, getConfig().groundReach);
    BlockRef cell = start;
    for (int step = 0; step < reach && !cell.isPassable(); step++) {
      cell = cell.relative(0, 1, 0);
    }
    WorldRef world = cell.world();
    for (int step = 0; step < reach && cell.y() > world.minHeight() && cell.relative(0, -1, 0).isPassable(); step++) {
      cell = cell.relative(0, -1, 0);
    }
    return cell;
  }

  /** Thorns rise from the impact out to the radius; with {@code wither}, they crumble to dust where they stood. */
  private void show(PlayerRef player, Loc anchor, double radius, boolean wither) {
    cue(anchor, new FxCue(AxesDeclarations.CUE_BRIAR_HAFT, FxArgs.builder().number("radius", radius)
            .flag("wither", wither).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter plain) -> {
          if (wither) {
            plain.particle(Particles.dust(SkillMaterial.AXES_BARK, 0.8F), 16, 0D, 0.3D, 0D, radius * 0.6D, 0.01D)
                .sound(Sounds.BLOCK_GRASS_BREAK, 0.6F, 0.7F);
            return;
          }
          plain.ring(Particles.dust(SkillMaterial.HERBALISM_LEAF, 0.9F), radius, (int) Math.ceil(radius * 8), 0.2D)
              .particle(Particles.HAPPY_VILLAGER, 10, 0D, 0.4D, 0D, radius * 0.6D, 0D)
              .sound(BUSH_PLACE, 1F, 0.9F);
        });
  }

  /** Where a Worldsplitter throw landed. */
  private record Landing(Loc at) {
  }

  @ConfigDescription("A Worldsplitter throw sprouts a ring of thorny sweet berry bushes where it lands.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of the bush ring in blocks at levels 1, 2 and 3.", impact = "Higher values cover more ground.")
    double[] radiusByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "Seconds the bushes stand at levels 1, 2 and 3.", impact = "Higher values hold the thorns longer.")
    int[] secondsByLevel = {6, 8, 10};
    @ConfigDoc(value = "Ticks the bushes take to grow from sprouts to full.", impact = "Lower values make them full sooner.")
    int riseTicks = 4;
    @ConfigDoc(value = "Blocks searched up or down from the impact for the ground.", impact = "Higher values find the ground under higher hits.")
    int groundReach = 4;
    @ConfigDoc(value = "Blocks each bush may step up or down to follow uneven ground.", impact = "Higher values cover rougher ground.")
    int columnStep = 2;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
