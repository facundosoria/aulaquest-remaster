package com.aulaquest.grading.domain.rules;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class WorkerContractTest {

	/** Con el monolito en la 3, un worker de la 2 tiene que seguir recibiendo el campo. */
	@Test
	void desde_la_2_se_contesta_la_version_del_monolito_aunque_sea_mayor() {
		assertThat(WorkerContract.answer(2, 3)).isEqualTo(3);
		assertThat(WorkerContract.answer(3, 3)).isEqualTo(3);
		assertThat(WorkerContract.answer(1, 3)).isNull();
		assertThat(WorkerContract.answer(null, 3)).isNull();
	}
}
