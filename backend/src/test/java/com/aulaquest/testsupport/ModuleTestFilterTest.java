package com.aulaquest.testsupport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModuleTestFilterTest {

	@TempDir
	Path project;

	@BeforeEach
	void tres_modulos_en_cadena() throws IOException {
		// economy usa platform, market usa economy; community no usa a ninguno de los dos últimos.
		write("platform", "package com.aulaquest.platform.spi; public interface Clock {}");
		write("economy", "import com.aulaquest.platform.spi.Clock;");
		write("market", "import com.aulaquest.economy.spi.Wallet;");
		write("community", "import com.aulaquest.platform.spi.Clock;");
	}

	@Test
	void modulo_suma_los_que_dependen_de_el_directa_o_indirectamente() {
		ModuleTestFilter filter = new ModuleTestFilter(null, "economy", new SourceTree(project));

		assertThat(filter.modules()).containsExactly("economy", "market");
	}

	@Test
	void rapido_se_queda_con_el_modulo_pedido() {
		ModuleTestFilter filter = new ModuleTestFilter("economy,community", null, new SourceTree(project));

		assertThat(filter.modules()).containsExactly("community", "economy");
	}

	@Test
	void modulo_incluye_lo_transversal_y_rapido_no() {
		ModuleTestFilter modulo = new ModuleTestFilter(null, "economy", new SourceTree(project));
		ModuleTestFilter rapido = new ModuleTestFilter("economy", null, new SourceTree(project));

		assertThat(modulo.includes("com.aulaquest.economy.domain.LedgerTest")).isTrue();
		assertThat(modulo.includes("com.aulaquest.market.application.PurchaseIT")).isTrue();
		assertThat(modulo.includes("com.aulaquest.community.domain.PostTest")).isFalse();
		assertThat(modulo.includes("com.aulaquest.architecture.ModuleArchitectureTest")).isTrue();
		assertThat(rapido.includes("com.aulaquest.economy.domain.LedgerTest")).isTrue();
		assertThat(rapido.includes("com.aulaquest.market.application.PurchaseIT")).isFalse();
		assertThat(rapido.includes("com.aulaquest.architecture.ModuleArchitectureTest")).isFalse();
	}

	@Test
	void sin_pedido_corre_todo() {
		ModuleTestFilter filter = new ModuleTestFilter(null, null, new SourceTree(project));

		assertThat(filter.includes("com.aulaquest.community.domain.PostTest")).isTrue();
	}

	@Test
	void un_modulo_que_no_existe_se_rechaza() {
		assertThatThrownBy(() -> new ModuleTestFilter("economia", null, new SourceTree(project)))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("economia");
	}

	private void write(String module, String source) throws IOException {
		Path dir = Files.createDirectories(project.resolve("src/main/java/com/aulaquest").resolve(module));
		Files.writeString(dir.resolve("Any.java"), source);
	}
}
