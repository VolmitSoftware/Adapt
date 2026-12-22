package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.MobRef;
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

/**
 * Golemancy leading Swords, third ability: standing by one of your copper golems at a grindstone with a sword in hand,
 * the golem sharpens the blade, so it hits harder for a while after you head out.
 */
public final class GolemWhetstone extends PairAbility<GolemWhetstone.Config> {
  private static final DataKey<Long> SHARP_UNTIL = DataKey.adapt("golem-whetstone", DataCodecs.LONG);
  private static final Id GRINDSTONE = Id.minecraft("grindstone");
  private static final int WORK_TICKS = 30;
  private final Golems.Cooldowns golems = new Golems.Cooldowns();

  public GolemWhetstone(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("grindstone"));
    setInterval(5000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().sharpMillisByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().golemCooldownMillis, 0), 2);
    statLore(v, Format.f(getConfig().bonusDamage, 1), 3);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    golems.clear();
    super.unregister();
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  void pulse(PlayerRef player) {
    if (getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player)) {
      return;
    }
    ItemRef sword = player.inventory().mainHand();
    Long until = sword == null || !ItemKinds.isSword(sword) ? null : sword.data().get(SHARP_UNTIL);
    if (until != null && System.currentTimeMillis() < until) {
      e.setDamage(e.damage() + getConfig().bonusDamage);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef sword = player.inventory().mainHand();
    long now = System.currentTimeMillis();
    if (sword == null || sword.isEmpty() || !ItemKinds.isSword(sword)) {
      return Outcome.MISSED;
    }
    Long sharp = sword.data().get(SHARP_UNTIL);
    if (sharp != null && now < sharp) {
      return Outcome.MISSED;
    }
    for (GolemHandle golem : Golems.near(player, getConfig().ownerReach, (GolemHandle h) -> h.body() == GolemBody.COPPER
        && golems.ready(h.id(), now))) {
      BlockRef wheel = grindstone(golem.entity().location());
      if (wheel == null) {
        continue;
      }
      sword.data().set(SHARP_UNTIL, now + byLevel(getConfig().sharpMillisByLevel, use.level()));
      player.inventory().setMainHand(sword);
      golems.start(golem.id(), now, getConfig().golemCooldownMillis);
      MobRef body = golem.entity();
      if (GolemHands.hold(body, sword.copy(), WORK_TICKS)) {
        body.lookAt(wheel.center());
        cue(wheel.center().add(0, 0.6D, 0), FxCue.of(GolemancyDeclarations.CUE_WHET), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
            (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 6, 0.3D));
      } else {
        fx(body.location().add(0, 1, 0), FxPriority.AMBIENT, FxKind.AESTHETIC, player).burst(Particles.CRIT, 6, 0.3D);
      }
      return Outcome.INSTANT;
    }
    return Outcome.MISSED;
  }

  private @Nullable BlockRef grindstone(Loc at) {
    WorldRef world = at.world();
    int r = getConfig().grindstoneReach;
    for (int dy = -1; dy <= 1 && world != null; dy++) {
      for (int dx = -r; dx <= r; dx++) {
        for (int dz = -r; dz <= r; dz++) {
          BlockRef block = world.blockAt(at.blockX() + dx, at.blockY() + dy, at.blockZ() + dz);
          if (GRINDSTONE.equals(block.type())) {
            return block;
          }
        }
      }
    }
    return null;
  }

  @ConfigDescription("Your copper golems beside a grindstone sharpen the sword in your hand while you stand by them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a sharpened sword stays sharp at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep blades sharp longer.")
    long[] sharpMillisByLevel = {1_800_000L, 2_700_000L, 3_600_000L};
    @ConfigDoc(value = "Time each golem waits between two swords, in milliseconds.", impact = "Lower values sharpen faster.")
    long golemCooldownMillis = 60_000L;
    @ConfigDoc(value = "Extra damage a sharp sword deals per hit.", impact = "Higher values make sharp blades hit harder.")
    double bonusDamage = 1.5D;
    @ConfigDoc(value = "Blocks from the golem a grindstone may stand.", impact = "Higher values accept grindstones farther away.")
    int grindstoneReach = 3;
    @ConfigDoc(value = "Blocks from you a copper golem may stand to sharpen the sword in your hand.", impact = "Higher values let golems farther away sharpen.")
    double ownerReach = 4D;
  }
}
