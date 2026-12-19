package com.aulaquest.courses.api.dto;

import com.aulaquest.courses.application.CourseBaseInput;

/**
 * @param name obligatorio, hasta 200
 * @param shortName opcional, hasta 50
 * @param shortDescription opcional, hasta 255
 * @param longDescription opcional, hasta 4.000
 */
public record CourseBaseRequest(String name, String shortName, String shortDescription, String longDescription) {

	public CourseBaseInput toInput() {
		return new CourseBaseInput(name, shortName, shortDescription, longDescription);
	}
}
