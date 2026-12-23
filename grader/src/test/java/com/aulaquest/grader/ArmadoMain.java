package com.aulaquest.grader;

import static com.aulaquest.grader.worker.World.completed;
import static com.aulaquest.grader.worker.World.corridor;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;

import com.aulaquest.grader.config.Configs;
import com.aulaquest.grader.config.GraderConfig;
import com.aulaquest.grader.container.PaperDocker;
import com.aulaquest.grader.worker.Worker;

/**
 * El proceso de {@code ArmadoTest}: el arranque de verdad, con un corredor y un Docker de mentira. Sale cuando se le
 * cierra la entrada, con {@code System.exit}, que corre los enganches del apagado como lo hace SIGTERM.
 *
 * <p>Argumentos: configuración, cgroup de la primera pregunta y de las siguientes, CPU y milisegundos entre barridos.
 */
public final class ArmadoMain {

	private ArmadoMain() {
	}

	public static void main(String[] args) throws Exception {
		GraderConfig config = GraderConfig.load(Path.of(args[0]), name -> Configs.TOKEN);
		Thread.ofPlatform().daemon().start(() -> {
			try {
				System.in.readAllBytes();
			} catch (IOException e) {
				// Sin entrada: se sale igual.
			}
			System.exit(0);
		});
		Worker.Timing timing = new Worker.Timing(Duration.ofMillis(50), Duration.ofMillis(Long.parseLong(args[4])),
				Duration.ofSeconds(5));
		int code = GraderMain.serve(config, Optional.of(corridor(completed(""))),
				() -> PaperDocker.api(args[1], args[2], Integer.parseInt(args[3]), System.out::println), timing,
				System.out, System.out);
		System.exit(code);
	}
}
