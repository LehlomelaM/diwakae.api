package co.za.diwakae.event.image;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ImageVariantPolicyTest {

    @Test
    void sourceNarrowerThanCard_emitsOnlyOneCardVariantAtItsOwnWidth() {
        List<ImageVariantPolicy.VariantSpec> specs = ImageVariantPolicy.specs(479, 300);

        assertThat(specs).containsExactly(new ImageVariantPolicy.VariantSpec("card", 479, 300));
    }

    @Test
    void sourceAtCardBoundary_startsWithACardVariant() {
        List<ImageVariantPolicy.VariantSpec> specs = ImageVariantPolicy.specs(480, 300);

        assertThat(specs).containsExactly(new ImageVariantPolicy.VariantSpec("card", 480, 300));
    }

    @Test
    void sourceAtMediumBoundary_addsTheMediumVariant() {
        List<ImageVariantPolicy.VariantSpec> specs = ImageVariantPolicy.specs(960, 600);

        assertThat(specs).containsExactly(
                new ImageVariantPolicy.VariantSpec("card", 480, 300),
                new ImageVariantPolicy.VariantSpec("medium", 960, 600));
    }

    @Test
    void sourceAtLargeBoundary_addsAllThreeVariants() {
        List<ImageVariantPolicy.VariantSpec> specs = ImageVariantPolicy.specs(1600, 1000);

        assertThat(specs).containsExactly(
                new ImageVariantPolicy.VariantSpec("card", 480, 300),
                new ImageVariantPolicy.VariantSpec("medium", 960, 600),
                new ImageVariantPolicy.VariantSpec("large", 1600, 1000));
    }
}
