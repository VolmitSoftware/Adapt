package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.platform.entity.ExperienceOrbRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;

/** An experience orb for the fetch tests. */
final class PetOrb extends FakeEntity implements ExperienceOrbRef {
  private int experience;
  private int count = 1;

  PetOrb(Loc at, int experience) {
    super(Id.minecraft("experience_orb"), at);
    this.experience = experience;
  }

  @Override
  public int experience() {
    return experience;
  }

  @Override
  public void setExperience(int experience) {
    this.experience = experience;
  }

  @Override
  public int count() {
    return count;
  }

  @Override
  public void setCount(int count) {
    this.count = count;
  }
}
