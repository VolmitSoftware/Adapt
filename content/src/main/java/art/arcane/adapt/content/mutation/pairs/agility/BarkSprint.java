package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PairAbsorption;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Axes, second ability: sprinting on the ground with an axe in the main hand wraps you in bark, one
 * point of absorption per second up to a cap, and every axe kill puts two back. While you have bark, knockback is
 * halved. Putting the axe away sheds it.
 */
public final class BarkSprint extends PairAbility<BarkSprint.Config> {
  private static final Id CUE = Id.adapt("agility/bark_plates");
  private static final Id BARK_PLATES = LayerLook.declare(Id.adapt("agility/bark_plates"),
      LayerLook.tint(Id.minecraft("oak_log"), 0xCC8A6A44).withCount());
  private static final Id OAK_WOOD = Id.minecraft("oak_wood");
  private static final Id WOOD_HIT = Id.minecraft("block.wood.hit");
  private static final String SLOT = "bark-sprint";
  private static final long TICK_MILLIS = 1_000L;
  private final Map<UUID, Boolean> barked = playerState();

  public BarkSprint(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
    setInterval(TICK_MILLIS);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().capByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().killRefill, 0), 2);
    statLore(v, Format.pc(getConfig().knockbackResist, 0), 3);
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> grow(player));
      }
    }
  }

  private boolean holdsAxe(PlayerRef player) {
    return ItemKinds.isAxe(player.inventory().mainHand());
  }

  /** One second of sprinting adds bark; a running player without the axe loses what they had. */
  private void grow(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || !holdsAxe(player)) {
      shed(player);
      return;
    }
    double cap = byLevel(getConfig().capByLevel, level);
    boolean running = player.isSprinting() && player.isOnGround() && player.vehicle() == null && !player.isInWater();
    double bark = player.absorption();
    if (running && bark < cap) {
      bark = Math.min(cap, bark + getConfig().barkPerSecond);
      PairAbsorption.set(this, player, bark);
      barked.put(player.uuid(), true);
      show(player, (int) bark, false, false);
    }
    keepResist(player);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    PlayerRef player = e.player();
    if (barked.containsKey(player.uuid())) {
      AdaptApi.scheduler().runEntity(player, () -> {
        if (!holdsAxe(player)) {
          shed(player);
        }
      }, 1);
    }
  }

  /** A hit on bark rings off wood, and the knockback resistance follows what the hit leaves. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.isCancelled() || !barked.containsKey(player.uuid())) {
      return;
    }
    if (player.absorption() > 0D) {
      show(player, (int) player.absorption(), false, true);
    }
    AdaptApi.scheduler().runEntity(player, () -> keepResist(player), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    PlayerRef killer = e.killer();
    if (e.platformCancelled() || killer == null || killer.uuid().equals(victim.uuid())
        || GolemKillCredit.isGolemKill(victim) || getActiveLevel(killer) <= 0 || !holdsAxe(killer)) {
      return;
    }
    fire(killer, victim, victim.location(), Mutations.farmed(killer, victim), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    if (context(EntityDeathEvent.class) == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double cap = byLevel(getConfig().capByLevel, use.level());
    double bark = Math.min(cap, player.absorption() + getConfig().killRefill);
    if (bark <= player.absorption()) {
      return Outcome.MISSED;
    }
    PairAbsorption.set(this, player, bark);
    barked.put(player.uuid(), true);
    keepResist(player);
    show(player, (int) bark, true, false);
    return Outcome.QUIET;
  }

  private void keepResist(PlayerRef player) {
    if (player.absorption() > 0D && barked.containsKey(player.uuid())) {
      AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.KNOCKBACK_RESISTANCE,
          getConfig().knockbackResist, AttributeOperation.ADD_VALUE, getConfig().resistTicks);
    } else {
      AdaptAttributeService.get().remove(player, getId().toString(), SLOT, Attributes.KNOCKBACK_RESISTANCE);
      if (player.absorption() <= 0D) {
        barked.remove(player.uuid());
        LayerPort.current().hide(player, BARK_PLATES);
      }
    }
  }

  private void shed(PlayerRef player) {
    if (barked.remove(player.uuid()) != null) {
      player.setAbsorption(0D);
      AdaptAttributeService.get().remove(player, getId().toString(), SLOT, Attributes.KNOCKBACK_RESISTANCE);
      LayerPort.current().hide(player, BARK_PLATES);
    }
  }

  private void show(PlayerRef player, int points, boolean refill, boolean struck) {
    if (LayerPort.current().available()) {
      LayerPort.current().show(player, LayerSpec.of(BARK_PLATES).value(points).forTicks((int) getConfig().layerTicks));
    }
    FxCue cue = new FxCue(CUE, AgilityMoves.args(this).integer("points", points).flag("refill", refill)
        .flag("struck", struck).build());
    cue(player.location().add(0D, 1D, 0D), cue, FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(OAK_WOOD)), refill ? 10 : 4,
            0.35D, 0.5D, 0.35D, 0.02D, 0D)
        .sound(struck ? WOOD_HIT : refill ? Sounds.BLOCK_WOOD_BREAK : Sounds.BLOCK_WOOD_PLACE, 0.5F, refill ? 1.1F : 1.3F));
  }

  @ConfigDescription("Sprinting with an axe builds bark absorption that axe kills top up and that halves knockback.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bark absorption points gained for each second of sprinting.", impact = "Higher values build bark faster.")
    double barkPerSecond = 1D;
    @ConfigDoc(value = "Most bark at levels 1, 2 and 3, in absorption points.", impact = "Higher values give a thicker hide.")
    double[] capByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Bark an axe kill restores, in absorption points.", impact = "Higher values refill faster in a crowd.")
    double killRefill = 2D;
    @ConfigDoc(value = "Share of knockback resisted while any bark holds.", impact = "Higher values keep you planted.")
    double knockbackResist = 0.5D;
    @ConfigDoc(value = "Ticks a knockback resistance grant lasts before the next check renews it.", impact = "Higher values leave the resistance on longer after the bark is gone.")
    long resistTicks = 30L;
    @ConfigDoc(value = "Ticks the bark layer on the body lasts before the next check renews it.", impact = "Higher values keep the layer longer.")
    long layerTicks = 40L;
  }
}
