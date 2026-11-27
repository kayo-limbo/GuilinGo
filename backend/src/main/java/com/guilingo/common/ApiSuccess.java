package com.guilingo.common;

import java.util.List;

public record ApiSuccess<T>(String requestId, T data, List<Issue> warnings) {
}
