package art.arcane.adapt.content.mutation.pairs.crafting;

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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.crafting.CarriedSupply;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Crafting leading Agility, third ability: once your last Air Dash charge is spent in the air, a wound spring burns an
 * iron nugget to give you one more, up to a few per airtime. Springs come back only on a real landing.
 */
public final class WoundSpring extends PairAbility<WoundSpring.Config> {
  private static final Id NUGGET = Id.minecraft("iron_nugget");
  private static final Id TRAPDOOR_CLOSE = Id.minecraft("block.iron_trapdoor.close");
  private final Map<UUID, Integer> sprung = playerState();
  private final Set<UUID> armed = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Long> airborneSince = playerState();
  private Subscription moves = Subscription.NONE;

  public WoundSpring(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_nugget"));
    requires(AgilityAirDash.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    moves = Skyrunner.onMove(this::moved);
  }

  @Override
  public void unregister() {
    moves.cancel();
    armed.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().extraDashesByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().strengthByLevel, level), 0), 2);
  }

  /**
   * After every Skyrunner move in the air: a spent armed charge counts as a spring, and with no charge left the next
   * spring is wound. The kernel predicts dashes on the client and refuses one with no charge, so the spring is a
   * charge granted ahead rather than a dash fired on the refused press.
   */
  private void moved(PlayerRef player, Skyrunner.Move move) {
    Skyrunner sky = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
    if (sky == null || player.isOnGround() || getActiveLevel(player) <= 0) {
      return;
    }
    int left = sky.charges.getOrDefault(player.uuid(), 0);
    if (left > 0) {
      return;
    }
    if (armed.remove(player.uuid())) {
      int level = getActiveLevel(player);
      sprung.merge(player.uuid(), 1, Integer::sum);
      if (move == Skyrunner.Move.DASH) {
        spring(player, level);
      }
    }
    if (sprung.getOrDefault(player.uuid(), 0) < byLevel(getConfig().extraDashesByLevel, getActiveLevel(player))
        && player.foodLevel() > 0 && AgilityDash.eligible(player)
        && CarriedSupply.find(player, (ItemRef item) -> NUGGET.equals(item.type())) != null) {
      fire(player, null, player.location(), false);
    }
  }

  /** Winds the next spring: the nugget goes first, then one dash charge is granted. */
  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (CarriedSupply.take(player, (ItemRef item) -> NUGGET.equals(item.type()), 1) != 1) {
      return Outcome.MISSED;
    }
    if (!AgilityDash.refundAirCharge(player)) {
      giveBack(player);
      return Outcome.MISSED;
    }
    armed.add(player.uuid());
    return Outcome.QUIET;
  }

  /** The spring fired: the dash runs at this level's share of its strength, with the spring's click and ring. */
  private void spring(PlayerRef player, int level) {
    double strength = byLevel(getConfig().strengthByLevel, level);
    Vec3 velocity = player.velocity();
    if (!MotionGrant.live()) {
      player.setVelocity(new Vec3(velocity.x() * strength, velocity.y(), velocity.z() * strength));
    }
    Vec3 flat = velocity.withY(0D);
    Vec3 direction = flat.lengthSquared() <= 1.0E-6D ? player.location().direction().withY(0D) : flat.normalize();
    Loc behind = player.location().add(direction.multiply(-getConfig().ringBehind)).add(0D, getConfig().ringHeight, 0D);
    cue(player, new FxCue(CraftingPairCues.WOUND_SPRING, FxArgs.builder().vector("direction", direction)
            .vector("contact", behind.position()).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .ring(Particles.itemCrack(AdaptApi.platform().host().items().create(NUGGET, 1)), 0.45D, 8, getConfig().ringHeight)
            .sound(TRAPDOOR_CLOSE, 0.8F, 1.6F));
    GuardFx.packCard(this, behind, player, PackLook.EDGE_RING, SkillMaterial.CRAFTING_COLD_IRON, 0.9D,
        GuardFx.facing(direction), 6, (PlayerRef viewer) -> true);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    UUID id = player.uuid();
    if (!player.isOnGround()) {
      if (sprung.containsKey(id) || armed.contains(id)) {
        airborneSince.putIfAbsent(id, AdaptApi.clock().tick());
      }
      return;
    }
    Long since = airborneSince.remove(id);
    if (armed.remove(id)) {
      giveBack(player);
    }
    BlockRef floor = player.world().blockAt(player.location()).relative(BlockFace.DOWN);
    if (since != null && AdaptApi.clock().tick() - since >= getConfig().minAirTicks && floor.isSolid()
        && !Catwalk.walkway(getSlot().pair(), floor)) {
      sprung.remove(id);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    if (armed.remove(e.player().uuid())) {
      giveBack(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    if (armed.remove(e.player().uuid())) {
      giveBack(e.player());
    }
    sprung.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    armed.remove(e.player().uuid());
    sprung.remove(e.player().uuid());
  }

  /** Returns a wound but unused spring's nugget. */
  private static void giveBack(PlayerRef player) {
    for (ItemRef left : player.inventory().addItem(AdaptApi.platform().host().items().create(NUGGET, 1))) {
      player.world().dropItem(player.location().position(), left);
    }
  }

  @ConfigDescription("With Air Dash spent in the air, an iron nugget winds a spring for one more dash.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Springs per airtime at levels 1, 2 and 3.", impact = "Higher values allow more extra dashes before landing.")
    int[] extraDashesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Share of the dash's strength a spring throws with at levels 1, 2 and 3.", impact = "Higher values throw the extra dash farther.")
    double[] strengthByLevel = {0.7D, 0.85D, 1.0D};
    @ConfigDoc(value = "Ticks off the ground before a landing on solid ground winds the springs back.", impact = "Higher values ignore longer hops.")
    int minAirTicks = 4;
    @ConfigDoc(value = "Blocks behind you where the spring's ring is drawn.", impact = "Higher values draw the ring farther back.")
    double ringBehind = 0.5D;
    @ConfigDoc(value = "Height above the feet where the spring's ring is drawn.", impact = "Higher values draw the ring higher on the body.")
    double ringHeight = 0.9D;
  }
}
