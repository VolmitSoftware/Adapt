package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Blocking leading Architect, third ability: while you carry a shield, creepers, ghast fireballs and wither blasts
 * near you break no block a player placed, and endermen cannot lift one. Each batch of saved blocks wears the shield a
 * little. TNT, end crystals and every player tool still work.
 */
public final class WardenOfWorks extends PairAbility<WardenOfWorks.Config> {
  private static final Id ENDERMAN = Id.minecraft("enderman");

  public WardenOfWorks(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chiseled_stone_bricks"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().blocksPerDurability, 0), 2);
  }

  /** Placed blocks leave the blast list before anything else reads it; natural blocks break as usual. */
  @Handle(priority = EventPriority.HIGH)
  public void blast(EntityExplodeEvent e) {
    if (e.isCancelled() || !spares(e.entity().type())) {
      return;
    }
    List<BlockRef> kept = new ArrayList<>();
    for (BlockRef block : e.blocks()) {
      if (XpProvenance.isPlayerPlaced(block)) {
        kept.add(block);
      }
    }
    PlayerRef holder = kept.isEmpty() ? null : holderNear(e.location());
    if (holder == null) {
      return;
    }
    e.blocks().removeAll(kept);
    fire(holder, null, e.location(), false, new Saved(kept, e.location()));
  }

  private boolean spares(Id type) {
    for (String source : getConfig().blastSources) {
      if (type.equals(Id.tryParse(source))) {
        return true;
      }
    }
    return false;
  }

  /** An enderman near a shield carrier leaves placed blocks where they are. */
  @Handle(priority = EventPriority.HIGH)
  public void pickup(EntityChangeBlockEvent e) {
    if (e.isCancelled() || !ENDERMAN.equals(e.entity().type()) || !e.to().isAir()
        || !XpProvenance.isPlayerPlaced(e.block())) {
      return;
    }
    if (holderNear(e.block().center()) != null) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Saved saved = context(Saved.class);
    if (saved == null) {
      return Outcome.MISSED;
    }
    PlayerRef holder = use.player();
    int wear = (int) Math.ceil(saved.blocks().size() / (double) Math.max(1, getConfig().blocksPerDurability));
    BlockingShields.wear(this, holder, wear);
    Vec3 mean = Vec3.ZERO;
    for (BlockRef block : saved.blocks()) {
      mean = mean.add(block.center().position());
    }
    mean = mean.multiply(1D / saved.blocks().size());
    Loc over = new Loc(saved.at().world(), mean.x(), mean.y(), mean.z(), 0F, 0F);
    Vec3 toward = holder.location().position().subtract(mean).withY(0D);
    GuardFx.cue(this, over, BlockingDeclarations.CUE_WARDEN_SHIMMER, FxArgs.builder()
            .vector("direction", toward.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : toward.normalize()).build(),
        FxPriority.COMBAT, holder, (FxEmitter fx) -> fx
            .dustBurst(SkillMaterial.BLOCKING_GLASS, 6, 0.4D, 0.7F)
            .sound(Sounds.ITEM_SHIELD_BLOCK, 0.4F, 1.4F));
    return Outcome.QUIET;
  }

  /** The nearest player with this ability who carries a shield and has {@code at} inside their radius, or null. */
  private @Nullable PlayerRef holderNear(Loc at) {
    PlayerRef best = null;
    double nearest = Double.MAX_VALUE;
    for (PlayerRef player : at.world().players()) {
      int level = getActiveLevel(player);
      if (level <= 0 || !usable() || !BlockingShields.held(this, player)) {
        continue;
      }
      double radius = byLevel(getConfig().radiusByLevel, level);
      double distance = player.location().distanceSquared(at);
      if (distance <= radius * radius && distance < nearest) {
        best = player;
        nearest = distance;
      }
    }
    return best;
  }

  /** The placed blocks one blast was kept from, and where it went off. */
  private record Saved(List<BlockRef> blocks, Loc at) {
  }

  @ConfigDescription("While you carry a shield, mob explosions near you break no placed blocks and endermen cannot lift them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from you within which blasts and endermen are held back, at levels 1, 2 and 3.", impact = "Higher values guard builds further away.")
    int[] radiusByLevel = {24, 32, 40};
    @ConfigDoc(value = "Saved blocks that cost the shield one durability.", impact = "Lower values wear the shield faster.")
    int blocksPerDurability = 8;
    @ConfigDoc(value = "Entity types whose explosions spare placed blocks.", impact = "Remove a type to let its blasts break builds again.")
    String[] blastSources = {"minecraft:creeper", "minecraft:fireball", "minecraft:wither_skull", "minecraft:wither"};
  }
}
