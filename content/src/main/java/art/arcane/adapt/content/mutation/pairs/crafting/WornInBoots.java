package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityWindUp;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Crafting leading Agility, first ability: boots you craft come out broken in. Wearing them, a sprint starts with a
 * burst of speed in place of Wind Up's slow start.
 */
public final class WornInBoots extends PairAbility<WornInBoots.Config> {
  private static final Id SPEED = Id.minecraft("speed");

  public WornInBoots(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_boots"));
    requires(AgilityWindUp.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().startByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    ItemRef boots = e.result();
    if (boots != null && !boots.isEmpty() && boots.type().path().endsWith("_boots") && getActiveLevel(e.player()) > 0) {
      ItemRef worn = boots.copy();
      Forging.stamp(worn, e.player());
      e.setResult(worn);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSprintEvent e) {
    PlayerRef player = e.player();
    if (e.isSprinting() && wearing(player) && getActiveLevel(player) > 0 && Parents.learned(player, AgilityWindUp.ID)) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    int ticks = (int) Math.round(getConfig().burstTicks * byLevel(getConfig().startByLevel, use.level()) / 0.4D);
    PlayerRef player = use.player();
    if (MotionGrant.live()) {
      Vec3 forward = player.location().direction().withY(0D);
      if (forward.lengthSquared() > 1.0E-6D) {
        MotionPush.add(player, forward.normalize().multiply(getConfig().burstPush * byLevel(getConfig().startByLevel, use.level()) / 0.4D));
      }
    }
    player.addEffect(EffectInstance.of(SPEED, Math.max(10, ticks), 0).withParticles(false));
    return Outcome.INSTANT;
  }

  private static boolean wearing(PlayerRef player) {
    return Forging.craftedBy(player.inventory().armor(EquipmentSlot.FEET), player);
  }

  @ConfigDescription("Boots you craft are broken in: sprints start fast.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far toward top speed a sprint starts at levels 1, 2 and 3.", impact = "Higher values give a longer starting burst.")
    double[] startByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Ticks of Speed I at the top start share, scaled down for lower levels.", impact = "Higher values make the burst last longer.")
    int burstTicks = 40;
    @ConfigDoc(value = "Forward push of the sprint start at the middle level where the client predicts motion.", impact = "Higher values launch the sprint harder.")
    double burstPush = 0.35D;

    public Config() {
      cooldownMillisByLevel = new long[]{3_000L, 3_000L, 3_000L};
    }
  }
}
