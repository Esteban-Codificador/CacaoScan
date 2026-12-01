# Integración del modelo entrenado

Este documento explica cómo pasar del clasificador de demostración al modelo real.

---

## 1. Estado actual: modelo entrenado e integrado

- El modelo **está entrenado, evaluado e integrado**: `app/src/main/assets/cacao_pod_classifier.tflite`
  (3,3 MB, cuantización de pesos).
- Arquitectura: **MobileNetV3Large** preentrenada en ImageNet, con transferencia de aprendizaje en dos
  fases (cabeza con la base congelada, y luego ajuste fino del 30 % final de la red). Entrenado con
  TensorFlow/Keras en Google Colab y exportado a TensorFlow Lite.
- Datos: imágenes de vainas en dos carpetas, `afectada` y `sana`, divididas en 70 % entrenamiento,
  15 % validación y 15 % prueba, con aumento de datos (giros, volteos, zoom, brillo y contraste).
- Mientras el archivo exista, la app usa `TfLitePodClassifier` y **no** muestra el aviso de modo
  demostración. Si se borra, vuelve a `MockPodClassifier` (ver sección 2).

### Resultados en el conjunto de prueba (RNF04)

Evaluados sobre **280 imágenes que el modelo nunca vio** (185 afectadas, 95 sanas), con umbral 0,5:

| Métrica | Valor |
|---|---|
| **Exactitud** | **86,8 %**: cumple RNF04 (≥ 85 %) |
| AUC | 0,932 |

| Clase | Precisión | Sensibilidad (recall) | F1 | Imágenes |
|---|---|---|---|---|
| Afectada | 0,898 | 0,903 | 0,900 | 185 |
| Sana | 0,809 | 0,800 | 0,804 | 95 |

Matriz de confusión (derivada de las métricas anteriores):

| | Predicho afectada | Predicho sana |
|---|---|---|
| **Real afectada** | 167 | 18 |
| **Real sana** | 19 | 76 |

Lectura: el modelo detecta el 90 % de las vainas con monilia. El error más costoso, una vaina enferma
clasificada como sana, ocurrió en 18 de 185 casos. La clase sana tiene menos imágenes y por eso rinde
algo peor. En la app, el `AgenteDecision` no da un resultado definitivo cuando la confianza es menor
que 0,75: pide una segunda foto o declara el resultado inconcluso (ver `agents/` y
`UmbralesAgentes`).

> El cumplimiento de RNF04 es ajustado (86,8 % frente a 85 %). Para mejorar, convendría recoger más
> imágenes de vainas sanas y fotos tomadas en las condiciones reales de campo.

---

## 2. Cómo se elige el clasificador

Todo ocurre en un único punto, `ml/ClassifierProvider.kt`:

```
¿Existe assets/cacao_pod_classifier.tflite?
        │
        ├── No  ──►  MockPodClassifier      (modo demostración, aviso en pantalla)
        │
        └── Sí  ──►  TfLitePodClassifier    (modelo real)
                        │
                        └── ¿falla al cargar?  ──►  MockPodClassifier
```

Si el archivo existe pero está corrupto o tiene un formato no soportado, se vuelve al modo
demostración en lugar de dejar la aplicación inutilizable. El usuario verá con claridad que los
resultados son simulados.

---

## 3. Pasos para integrar el modelo real

### Paso 1 — Colocar el archivo

Copiar el modelo entrenado en:

```
app/src/main/assets/cacao_pod_classifier.tflite
```

Si se prefiere otro nombre, cambiarlo en `ModelSpec.DEFAULT_ASSET_FILE_NAME`.

### Paso 2 — Confirmar los parámetros en `ModelSpec.kt`

La configuración del modelo entrenado está en `ModelSpec.MOBILENETV3_CACAO_V1` y es la que inyecta
`ClassifierModule`. Los valores por defecto de `ModelSpec()` son genéricos y solo los usan las pruebas.
Valores **verificados sobre el `.tflite` real**:

| Parámetro | Valor | Cómo se confirmó |
|---|---|---|
| `inputWidth` / `inputHeight` | 224 × 224 | Tensor de entrada `[1, 224, 224, 3]` |
| `normalization` | `RAW_0_255` | Entrada `float32`. MobileNetV3 de Keras trae la normalización dentro del modelo (`include_preprocessing=True`): **no se divide entre 255**. Con `ZERO_TO_ONE` el modelo devuelve casi siempre el mismo valor (unos 0,27) para cualquier imagen |
| `resizeMode` | `STRETCH` | `image_dataset_from_directory` redimensiona la imagen completa sin recortar |
| `outputFormat` | `SIGMOID_SINGLE` | Tensor de salida `[1, 1]` |
| `labelOrder` | `[MONILIA_AFFECTED, HEALTHY]` | Orden alfabético de las carpetas: `afectada` = 0, `sana` = 1. La sigmoide es la probabilidad de **sana** |
| `modelVersion` | `mobilenetv3-large-cacao-v1` | Identificador para el historial |

`ModelSpecTest` fija estos valores: si alguien los cambia por error, las pruebas fallan.

### Paso 3 — Obtener esos valores del archivo

Con Python, sobre el `.tflite` ya exportado:

```python
import tensorflow as tf

interpreter = tf.lite.Interpreter(model_path="cacao_pod_classifier.tflite")
interpreter.allocate_tensors()

print("ENTRADA :", interpreter.get_input_details())
print("SALIDA  :", interpreter.get_output_details())
```

- `shape` de la entrada da `inputWidth` e `inputHeight` (formato `[1, alto, ancho, 3]`).
- `dtype` `float32` → `ZERO_TO_ONE`, `MINUS_ONE_TO_ONE` o `RAW_0_255` según el preprocesamiento del
  entrenamiento; `uint8` → `UINT8_RAW`.
- `shape` de la salida `[1, 2]` → `SOFTMAX_TWO_CLASS`; `[1, 1]` → `SIGMOID_SINGLE`.
- El orden de las etiquetas es el que se usó al construir el generador de datos durante el
  entrenamiento (con `image_dataset_from_directory`, es el orden **alfabético** de las carpetas).

### Paso 4 — Verificar

1. Instalar y comprobar que **desaparece el aviso de modo demostración**.
2. Comprobar en la pantalla de resultado que el «Tiempo de análisis» está **por debajo de 5000 ms**
   en un dispositivo de gama media (RNF01).
3. Fotografiar vainas de estado conocido y comprobar que las categorías no salen invertidas.

---

## 4. El runtime de inferencia

Se usa `org.tensorflow:tensorflow-lite:2.17.0`.

**Por qué no LiteRT**, que es su sucesor oficial: los artefactos publicados de LiteRT
(`com.google.ai.edge.litert:litert` y `litert-api`) declaran **el mismo espacio de nombres**, y
AGP 9 rechaza esa duplicidad al fusionar el manifiesto. Se verificó con las versiones 2.1.6 y 2.2.0
y el fallo es idéntico:

```
Namespace 'com.google.ai.edge.litert' is used in multiple modules and/or libraries
```

La API de programación es la misma (`org.tensorflow.lite.Interpreter`), de modo que migrar a LiteRT
cuando se corrija ese empaquetado consistirá en cambiar una línea de `app/build.gradle.kts`.

### Detalles de la implementación

- **Carga por *memory mapping*:** el archivo se mapea desde el APK y el sistema pagina solo lo
  necesario, en lugar de leer el modelo entero a memoria (importante en gama media, RNF07).
- **Un solo intérprete, reutilizado:** crearlo en cada clasificación consumiría buena parte del
  presupuesto de 5 s de RNF01. Como no es seguro para uso concurrente, las llamadas se serializan
  con un `Mutex`.
- **Sin compresión en el APK:** `app/build.gradle.kts` declara `noCompress += "tflite"`, porque la
  carga por memory mapping exige que el archivo no esté comprimido.
- **Tipo de salida consultado al modelo:** si la capa de salida es `UINT8`, se descuantiza con la
  escala y el punto cero que declara el propio archivo, en lugar de asumir un formato.

---

## 5. Lo que NO debe hacerse dentro de Android Studio

El entrenamiento del modelo es un proceso **independiente** (notebook, Python, TensorFlow/Keras).
La aplicación solo consume el resultado. No se debe:

- entrenar ni reentrenar dentro de la app;
- descargar el modelo desde internet (rompería RNF02 y exigiría el permiso de red);
- ajustar umbrales «a ojo» para que los resultados parezcan mejores.

---

## 6. Evaluación del modelo (fuera de la app)

RNF04 exige evaluar con exactitud, precisión, sensibilidad y matriz de confusión. Eso se hace sobre
el conjunto de prueba, en el entorno de entrenamiento. Los resultados del modelo actual están en la
sección 1 de este documento. La aplicación no puede
—ni debe— afirmar nada sobre su propia exactitud.

Lo que la aplicación **sí** aporta como evidencia es el **tiempo real de inferencia**, que mide y
guarda en cada revisión del historial. Esa es la evidencia de RNF01.
