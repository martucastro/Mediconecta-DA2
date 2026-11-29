# ADR 0009: Factory para crear y validar las entradas de la historia clínica

- **Estado:** Aceptada
- **Fecha:** 2026-09-12 (decisión); registrada como ADR el 2026-11-29

> **En una línea:** la fachada de historia clínica no decide qué subclase de `EntradaClinica` instanciar. Lo hace `EntradaClinicaFactory.crear`, que lee el campo `tipo` del `NuevaEntradaDTO`, exige los campos de ese tipo y rechaza lo inválido con `DatosInvalidosException` (→ 400). Es el único lugar del código de producción que hace `new` de `Antecedente`, `Diagnostico` o `Receta`.

## Contexto

- Una historia clínica tiene tres tipos de entrada: `Antecedente`, `Diagnostico` y `Receta`. Las tres heredan de la entidad abstracta `EntradaClinica` y comparten la tabla `entradas_clinicas` (`InheritanceType.SINGLE_TABLE`), con la columna discriminadora `tipo` y los valores del enum `TipoEntrada`.
- El cliente manda un único DTO plano, `NuevaEntradaDTO`, con el campo `tipo` y los campos de los tres tipos; los que no corresponden viajan nulos.
- Cada tipo exige campos distintos, y lo que es obligatorio en uno es normal que falte en otro:
  - antecedente: `tipoAntecedente` y `detalle`;
  - diagnóstico: `codigoCIE10` y `descripcion`;
  - receta: `medicamento`, `dosis` y `diasTratamiento` entre 1 y 365.
- Hay dos operaciones de la fachada `ServicioDeHistoriaClinica` que crean entradas:
  - `agregarEntrada`, que crea una entrada de cualquier tipo;
  - `registrarConsulta`, que crea un diagnóstico y sus recetas en una sola transacción. Si una receta es inválida, toda la consulta se revierte.
- Con `SINGLE_TABLE`, las columnas propias de cada subclase admiten nulos en la base. La base no puede exigir que una receta tenga medicamento: eso lo tiene que hacer la aplicación. Además, un texto más largo que su columna llega al `INSERT` y sale como un 500, cuando en realidad es un error del cliente.

## Decisión

1. **Una clase decide el tipo.** `EntradaClinicaFactory` (`@ApplicationScoped`, en `historiaclinica.negocio`) expone un solo método, `crear(NuevaEntradaDTO, HistoriaClinica, Long profesionalId)`. Hace un `switch` sobre `TipoEntrada` y delega en `crearAntecedente`, `crearDiagnostico` o `crearReceta`. El `switch` no tiene rama `default`: si se agrega una constante al enum, el compilador obliga a cubrirla.
2. **Cada método valida los campos de su tipo.** El método privado `exigir` rechaza un valor nulo o en blanco, recorta los espacios y compara el largo con la misma constante que declara la columna (`Antecedente.MAX_DETALLE`, `Diagnostico.MAX_CODIGO_CIE10`, `Receta.MAX_MEDICAMENTO`, etc.). `crearReceta` exige además que `diasTratamiento` esté entre 1 y `Receta.MAX_DIAS_TRATAMIENTO`.
3. **Todo rechazo es `DatosInvalidosException`.** Esto incluye un DTO nulo o un `tipo` ausente. Es una `@ApplicationException(rollback = true)`: el contenedor la propaga sin envolverla, `DatosInvalidosMapper` la traduce a `400` y la transacción se revierte. Un `tipo` que no existe en el enum no llega al factory: JSON-B no puede leerlo y `ErrorInesperadoMapper` también responde `400`.
4. **La fachada solo orquesta.** `agregarEntrada` y `registrarConsulta` resuelven la historia y al profesional autenticado, llaman a `factory.crear` y persisten con `EntradaClinicaDAO`. `registrarConsulta` fija el tipo antes de llamar (`TipoEntrada.DIAGNOSTICO` para el diagnóstico y `TipoEntrada.RECETA` para cada receta), así que el cliente no puede colar otro tipo en esas posiciones.

## Alternativas consideradas

### A. Un `switch` sobre el tipo dentro de cada método de la fachada

Se descartó porque las validaciones de diagnóstico y receta quedarían escritas dos veces, en `agregarEntrada` y en `registrarConsulta`. Con el tiempo las dos copias divergen y la misma receta inválida se aceptaría por un camino y se rechazaría por el otro. Además, la fachada mezclaría transacción, autorización y reglas de cada tipo.

### B. Validar en los constructores (o en métodos estáticos) de cada entidad

Se descartó por dos motivos:

- Las entidades de `historiaclinica.datos` quedarían dependiendo de `DatosInvalidosException`, que pertenece a la capa de negocio. Además, JPA exige un constructor vacío y setters públicos, así que la validación del constructor se puede saltear.
- La validación quedaría en las entidades, pero la elección de la subclase seguiría en la fachada.

### C. Solo anotaciones de Bean Validation sobre el DTO

Se descartó porque el DTO es plano: un `@NotBlank` sobre `medicamento` rechazaría cualquier diagnóstico. Hacerlo depender del tipo requiere grupos o una restricción de clase propia, que vuelve a ser un `switch`, solo que escondido. Además, ningún otro componente del proyecto usa `jakarta.validation`, así que se habría sumado un mecanismo nuevo para un solo caso.

### D. Un endpoint REST por tipo de entrada

Por ejemplo, `/entradas/recetas`, `/entradas/diagnosticos`, etc. Se descartó porque:

- triplica los recursos y los métodos de la fachada;
- cambia el contrato que ya usa el frontend;
- no resuelve `registrarConsulta`, que recibe un diagnóstico y varias recetas en el mismo pedido.

### E. Deserialización polimórfica del JSON

Se trata de que JSON-B (el proyecto no usa Jackson) instancie directamente la subclase según `tipo`, con `@JsonbTypeInfo`. Se descartó por dos motivos:

- Ataría el formato del cable a la jerarquía de entidades, o bien obligaría a crear una jerarquía paralela de DTO.
- No elimina las validaciones por tipo, que seguirían haciendo falta en algún lugar.

## Consecuencias

### Positivas

- **Las reglas de cada tipo están en un solo lugar y se prueban sin contenedor.** `EntradaClinicaFactoryTest` instancia el factory con `new` y cubre:
  - la subclase creada para cada tipo;
  - los campos exigidos por cada tipo;
  - los límites de `diasTratamiento`;
  - un texto más largo que la columna, que se rechaza como dato inválido y no como un 500.
- **Las dos operaciones de la fachada aplican las mismas reglas.** Una receta inválida dentro de `registrarConsulta` corta la consulta entera, y el rollback deshace el diagnóstico y las recetas ya guardadas (`ServicioDeHistoriaClinicaTest.unaRecetaInvalidaCortaLaConsultaEntera`).
- **Es verificable con un `grep`.** Fuera del factory, nadie en `src/main/java` construye `Antecedente`, `Diagnostico` ni `Receta`.

### Negativas

- **Agregar un tipo no se resuelve solo en el factory.** El javadoc del factory dice que agregar un cuarto tipo no obliga a tocar el servicio, y es cierto. Pero sí hay que tocar el enum `TipoEntrada`, crear la entidad nueva, sumar sus campos al `NuevaEntradaDTO` plano y agregar una rama a la cadena de `instanceof` de `presentacion.EntradaClinicaDTO`, que hace el camino inverso.
- **El DTO plano no documenta qué campos van con cada tipo.** El cliente puede mandar campos de otro tipo y se ignoran en silencio.
- **El código CIE-10 solo se valida por presencia y largo** (hasta 10 caracteres). Un código con formato inválido se guarda igual.
- **El chequeo de DTO nulo está repetido.** `agregarEntrada` y `crear` lo hacen los dos, con el mismo mensaje.

## Referencias en el código

- [`historiaclinica/negocio/EntradaClinicaFactory.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/historiaclinica/negocio/EntradaClinicaFactory.java)
- [`historiaclinica/negocio/NuevaEntradaDTO.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/historiaclinica/negocio/NuevaEntradaDTO.java) y [`RegistrarConsultaDTO.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/historiaclinica/negocio/RegistrarConsultaDTO.java)
- [`historiaclinica/negocio/ServicioDeHistoriaClinica.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/historiaclinica/negocio/ServicioDeHistoriaClinica.java)
- [`historiaclinica/datos/EntradaClinica.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/historiaclinica/datos/EntradaClinica.java), [`Antecedente.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/historiaclinica/datos/Antecedente.java), [`Diagnostico.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/historiaclinica/datos/Diagnostico.java), [`Receta.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/historiaclinica/datos/Receta.java) y [`TipoEntrada.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/historiaclinica/datos/TipoEntrada.java)
- [`historiaclinica/presentacion/EntradaClinicaDTO.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/historiaclinica/presentacion/EntradaClinicaDTO.java)
- [`comun/negocio/DatosInvalidosException.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/comun/negocio/DatosInvalidosException.java), [`DatosInvalidosMapper.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/DatosInvalidosMapper.java) y [`ErrorInesperadoMapper.java`](../../src/main/java/ar/edu/uade/da2/mediconecta/ErrorInesperadoMapper.java)
- [`EntradaClinicaFactoryTest.java`](../../src/test/java/ar/edu/uade/da2/mediconecta/historiaclinica/negocio/EntradaClinicaFactoryTest.java) y [`ServicioDeHistoriaClinicaTest.java`](../../src/test/java/ar/edu/uade/da2/mediconecta/historiaclinica/negocio/ServicioDeHistoriaClinicaTest.java)
- Documento final, [sección 4](../documento-final.md); documentación funcional, [historia clínica](../documentacion-funcional.md)
