from __future__ import annotations

import tensorflow as tf


def build_model(
    image_size: int,
    num_classes: int,
    dropout: float,
    weights: str | None = "imagenet",
) -> tuple[tf.keras.Model, tf.keras.Model]:
    inputs = tf.keras.Input(shape=(image_size, image_size, 3), name="image")
    backbone = tf.keras.applications.MobileNetV3Small(
        input_shape=(image_size, image_size, 3),
        alpha=1.0,
        minimalistic=False,
        include_top=False,
        weights=weights,
        include_preprocessing=False,
    )
    backbone.trainable = False
    x = backbone(inputs, training=False)
    x = tf.keras.layers.GlobalAveragePooling2D(name="global_average_pool")(x)
    x = tf.keras.layers.Dropout(dropout, name="dropout")(x)
    outputs = tf.keras.layers.Dense(num_classes, activation="softmax", name="condition_probabilities")(x)
    return tf.keras.Model(inputs, outputs, name="image_condition_mobilenetv3small"), backbone


def build_multilabel_model(
    image_size: int,
    num_classes: int,
    dropout: float,
    weights: str | None = "imagenet",
) -> tuple[tf.keras.Model, tf.keras.Model]:
    inputs = tf.keras.Input(shape=(image_size, image_size, 3), name="image")
    backbone = tf.keras.applications.MobileNetV3Small(
        input_shape=(image_size, image_size, 3),
        alpha=1.0,
        minimalistic=False,
        include_top=False,
        weights=weights,
        include_preprocessing=False,
    )
    backbone.trainable = False
    x = backbone(inputs, training=False)
    x = tf.keras.layers.GlobalAveragePooling2D(name="global_average_pool")(x)
    x = tf.keras.layers.Dropout(dropout, name="dropout")(x)
    outputs = tf.keras.layers.Dense(num_classes, activation="sigmoid", name="condition_probabilities")(x)
    return tf.keras.Model(inputs, outputs, name="image_condition_multilabel_mobilenetv3small"), backbone


def compile_multilabel_model(model: tf.keras.Model, learning_rate: float) -> None:
    from .multilabel import MaskedBinaryAccuracy, MaskedBinaryCrossentropy

    model.compile(
        optimizer=tf.keras.optimizers.Adam(learning_rate=learning_rate),
        loss=MaskedBinaryCrossentropy(),
        metrics=[MaskedBinaryAccuracy()],
    )


def compile_model(model: tf.keras.Model, learning_rate: float) -> None:
    model.compile(
        optimizer=tf.keras.optimizers.Adam(learning_rate=learning_rate),
        loss=tf.keras.losses.SparseCategoricalCrossentropy(),
        metrics=[tf.keras.metrics.SparseCategoricalAccuracy(name="accuracy")],
    )


def unfreeze_backbone_tail(backbone: tf.keras.Model, trainable_layers: int) -> None:
    backbone.trainable = True
    cutoff = max(0, len(backbone.layers) - trainable_layers)
    for index, layer in enumerate(backbone.layers):
        layer.trainable = index >= cutoff and not isinstance(layer, tf.keras.layers.BatchNormalization)
