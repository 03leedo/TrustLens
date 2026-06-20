from __future__ import annotations

import tensorflow as tf


@tf.keras.utils.register_keras_serializable(package="ImageCondition")
class MaskedBinaryCrossentropy(tf.keras.losses.Loss):
    """Binary cross entropy where negative y_true values mean unknown."""

    def __init__(self, name: str = "masked_binary_crossentropy", **kwargs: object) -> None:
        super().__init__(name=name, **kwargs)

    def call(self, y_true: tf.Tensor, y_pred: tf.Tensor) -> tf.Tensor:
        y_true = tf.cast(y_true, tf.float32)
        y_pred = tf.cast(y_pred, tf.float32)
        mask = tf.cast(y_true >= 0.0, tf.float32)
        targets = tf.maximum(y_true, 0.0)
        elementwise = tf.keras.backend.binary_crossentropy(targets, y_pred)
        known = tf.maximum(tf.reduce_sum(mask, axis=-1), 1.0)
        return tf.reduce_sum(elementwise * mask, axis=-1) / known


@tf.keras.utils.register_keras_serializable(package="ImageCondition")
class MaskedBinaryAccuracy(tf.keras.metrics.Metric):
    def __init__(self, threshold: float = 0.5, name: str = "masked_binary_accuracy", **kwargs: object) -> None:
        super().__init__(name=name, **kwargs)
        self.threshold = float(threshold)
        self.correct = self.add_weight(name="correct", initializer="zeros")
        self.known = self.add_weight(name="known", initializer="zeros")

    def update_state(
        self,
        y_true: tf.Tensor,
        y_pred: tf.Tensor,
        sample_weight: tf.Tensor | None = None,
    ) -> None:
        y_true = tf.cast(y_true, tf.float32)
        mask = tf.cast(y_true >= 0.0, tf.float32)
        targets = tf.maximum(y_true, 0.0)
        predicted = tf.cast(y_pred >= self.threshold, tf.float32)
        matches = tf.cast(tf.equal(targets, predicted), tf.float32) * mask
        if sample_weight is not None:
            weights = tf.cast(sample_weight, tf.float32)
            if weights.shape.rank == 1:
                weights = weights[:, tf.newaxis]
            matches *= weights
            mask *= weights
        self.correct.assign_add(tf.reduce_sum(matches))
        self.known.assign_add(tf.reduce_sum(mask))

    def result(self) -> tf.Tensor:
        return tf.math.divide_no_nan(self.correct, self.known)

    def reset_state(self) -> None:
        self.correct.assign(0.0)
        self.known.assign(0.0)

    def get_config(self) -> dict[str, object]:
        return {**super().get_config(), "threshold": self.threshold}
