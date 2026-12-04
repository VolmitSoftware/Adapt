package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Trag'Oul, first ability: an air dash through creatures drains health from each and heals you for it,
 * and a dash that drained enough of them gives the charge straight back.
 */
public final class BloodlineDash extends PairAbility<BloodlineDash.Config> {
  private static final Id CUE = Id.adapt("agility/bloodline_drain");
  private static final Rgb BLOOD = new Rgb(150, 18, 24);
  private static final long PIP_HOLD_TICKS = 30L;
  private final AgilityMoves.DashSpotter dashes = new AgilityMoves.DashSpotter(this, this::watchesDash, this::onDash);
  private final Map<UUID, Long> refilledAt = playerState();

  public BloodlineDash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().drainByLevel, level), 1), 1);
    statLore(v, Format.f(byLevel(getConfig().creaturesByLevel, level)), 2);
    statLore(v, Format.f(byLevel(getConfig().refillAfterByLevel, level)), 3);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    dashes.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerInteractEvent e) {
    dashes.after(e);
  }

  private boolean watchesDash(PlayerRef player) {
    return getActiveLevel(player) > 0;
  }

  private void onDash(PlayerRef player) {
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    double drain = byLevel(getConfig().drainByLevel, level);
    int[] drained = {0};
    PathSweep.follow(player, getConfig().sweepTicks, getConfig().reach, byLevel(getConfig().creaturesByLevel, level),
        () -> !player.isOnGround(), (LivingRef target) -> {
          if (getActiveDamageLevel(player, target) <= 0) {
            return false;
          }
          target.damage(drain, player);
          if (!Mutations.farmed(player, target)) {
            player.heal(drain);
          }
          if (MarkPort.current().renders(player)) {
            MarkPort.current().line(getId().toString(), target.uuid().toString(), player,
                target.location().add(0D, target.height() / 2D, 0D), player.location().add(0D, 1D, 0D),
                MarkStyle.outline(BLOOD), getConfig().threadTicks);
          }
          Vec3 toDasher = player.location().position().subtract(target.location().position());
          cue(target.location(), new FxCue(CUE, FxArgs.builder().id("ability", getId()).number("dx", toDasher.x()).number("dy", toDasher.y() + 1D).number("dz", toDasher.z()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
            Looks.tetherRig(this, target.location().add(0D, 1D, 0D), player.location().add(0D, 1D, 0D), 9, BLOOD, FxKind.AESTHETIC,
                player);
            fx.sound(Sounds.ENTITY_WITHER_HURT, 0.3F, 1.6F);
          });
          int needed = Math.min(byLevel(getConfig().refillAfterByLevel, level), byLevel(getConfig().creaturesByLevel, level));
          showPips(player, Math.min(++drained[0], needed), needed);
          if (drained[0] == needed) {
            refill(player, level);
          }
          return true;
        });
    return Outcome.INSTANT;
  }

  private void showPips(PlayerRef player, int count, int needed) {
    FxArgs pips = FxArgs.builder().integer(HudWidgets.COUNT, count).integer(HudWidgets.MAX, needed)
        .color(HudWidgets.COLOR, BLOOD).flag(HudWidgets.PULSE, count == needed).build();
    if (ScreenPort.current().hud(player, HudWidgets.PIPS, pips) && count == 1) {
      AdaptApi.scheduler().runEntity(player, () -> ScreenPort.current().clearHud(player, HudWidgets.PIPS),
          getConfig().sweepTicks + PIP_HOLD_TICKS);
    }
  }

  private void refill(PlayerRef player, int level) {
    long now = AgilityMoves.now();
    if (now - refilledAt.getOrDefault(player.uuid(), Long.MIN_VALUE / 2) >= byLevel(getConfig().refillTicksByLevel, level)
        && AgilityMoves.refundAirCharges(player, 1)) {
      refilledAt.put(player.uuid(), now);
    }
  }

  @ConfigDescription("An air dash through creatures drains them to heal you, and a big drain gives the charge back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health drained from each creature at levels 1, 2 and 3.", impact = "Higher values heal more per dash.")
    double[] drainByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Creatures one dash drains at levels 1, 2 and 3.", impact = "Higher values drain more of a crowd.")
    int[] creaturesByLevel = {3, 4, 5};
    @ConfigDoc(value = "Creatures drained in one dash that give the charge back at levels 1, 2 and 3.", impact = "Lower values refill more easily.")
    int[] refillAfterByLevel = {4, 3, 3};
    @ConfigDoc(value = "Least ticks between two refills at levels 1, 2 and 3.", impact = "Lower values refill more often.")
    long[] refillTicksByLevel = {200L, 160L, 120L};
    @ConfigDoc(value = "Ticks after the dash it still drains creatures.", impact = "Higher values reach further along the dash.")
    int sweepTicks = 10;
    @ConfigDoc(value = "How close a creature must come to be drained, in blocks.", impact = "Higher values drain wider.")
    double reach = 1.4D;
    @ConfigDoc(value = "Ticks a blood thread from a drained creature stays drawn.", impact = "Higher values keep the threads up longer.")
    int threadTicks = 12;
  }
}
