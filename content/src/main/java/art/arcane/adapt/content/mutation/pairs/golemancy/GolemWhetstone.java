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
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.InventoryRef;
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

import java.util.List;

/**
 * Golemancy leading Swords, third ability: copper golems at home with a grindstone in reach sharpen the swords in their
 * home chest, so your spare blades hit harder for a while once you pick them up.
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
    long now = System.currentTimeMillis();
    long until = now + byLevel(getConfig().sharpMillisByLevel, use.level());
    int sharpened = 0;
    for (GolemHandle golem : Golems.near(use.player(), getConfig().radius, (GolemHandle h) -> h.body() == GolemBody.COPPER
        && golems.ready(h.id(), now))) {
      InventoryRef chest = Golems.homeChest(golem);
      BlockRef wheel = chest == null || !atHome(golem) ? null : grindstone(golem.entity().location());
      if (wheel == null) {
        continue;
      }
      List<ItemRef> contents = chest.contents();
      for (int slot = 0; slot < contents.size(); slot++) {
        ItemRef item = contents.get(slot);
        Long sharp = item == null || item.isEmpty() ? null : item.data().get(SHARP_UNTIL);
        if (item != null && !item.isEmpty() && ItemKinds.isSword(item) && (sharp == null || sharp < now)) {
          item.data().set(SHARP_UNTIL, until);
          chest.setItem(slot, item);
          golems.start(golem.id(), now, getConfig().golemCooldownMillis);
          sharpened++;
          MobRef body = golem.entity();
          if (GolemHands.hold(body, item, WORK_TICKS)) {
            body.lookAt(wheel.center());
            cue(wheel.center().add(0, 0.6D, 0), FxCue.of(GolemancyDeclarations.CUE_WHET), FxPriority.AMBIENT, FxKind.AESTHETIC, use.player(),
                (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 6, 0.3D));
          } else {
            fx(body.location().add(0, 1, 0), FxPriority.AMBIENT, FxKind.AESTHETIC, use.player()).burst(Particles.CRIT, 6, 0.3D);
          }
          break;
        }
      }
    }
    return sharpened > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private boolean atHome(GolemHandle golem) {
    GolemAnchor chest = golem.state().homeChest();
    Loc at = golem.entity().location();
    double dx = at.x() - chest.x();
    double dz = at.z() - chest.z();
    return dx * dx + dz * dz <= getConfig().homeReach * getConfig().homeReach;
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

  @ConfigDescription("Copper golems at home beside a grindstone sharpen the swords in their home chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a sharpened sword stays sharp at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep blades sharp longer.")
    long[] sharpMillisByLevel = {1_200_000L, 1_800_000L, 2_400_000L};
    @ConfigDoc(value = "Time each golem waits between two swords, in milliseconds.", impact = "Lower values sharpen faster.")
    long golemCooldownMillis = 60_000L;
    @ConfigDoc(value = "Extra damage a sharp sword deals per hit.", impact = "Higher values make sharp blades hit harder.")
    double bonusDamage = 1.5D;
    @ConfigDoc(value = "Blocks from its home chest a golem counts as at home.", impact = "Higher values count golems farther out.")
    double homeReach = 6D;
    @ConfigDoc(value = "Blocks from the golem a grindstone may stand.", impact = "Higher values accept grindstones farther away.")
    int grindstoneReach = 3;
    @ConfigDoc(value = "Blocks from you within which golems sharpen.", impact = "Higher values reach farther homes.")
    double radius = 96D;
  }
}
