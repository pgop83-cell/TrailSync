package com.trailsync.nativo

/** Significado en castellano de los códigos de error estándar más habituales en motos de inyección. */
object ObdCodes {
    private val texts: Map<String, String> = """
P0030|Calefactor de la sonda lambda 1: circuito
P0031|Calefactor de la sonda lambda 1: señal baja
P0032|Calefactor de la sonda lambda 1: señal alta
P0036|Calefactor de la sonda lambda 2: circuito
P0037|Calefactor de la sonda lambda 2: señal baja
P0038|Calefactor de la sonda lambda 2: señal alta
P0105|Sensor de presión de admisión (MAP): circuito
P0106|Sensor de presión de admisión (MAP): valor fuera de rango
P0107|Sensor de presión de admisión (MAP): señal baja
P0108|Sensor de presión de admisión (MAP): señal alta
P0110|Sensor de temperatura del aire de admisión: circuito
P0111|Sensor de temperatura del aire de admisión: valor fuera de rango
P0112|Sensor de temperatura del aire de admisión: señal baja
P0113|Sensor de temperatura del aire de admisión: señal alta
P0115|Sensor de temperatura del refrigerante: circuito
P0116|Sensor de temperatura del refrigerante: valor fuera de rango
P0117|Sensor de temperatura del refrigerante: señal baja
P0118|Sensor de temperatura del refrigerante: señal alta
P0120|Sensor de posición del acelerador (TPS): circuito
P0121|Sensor de posición del acelerador (TPS): valor fuera de rango
P0122|Sensor de posición del acelerador (TPS): señal baja
P0123|Sensor de posición del acelerador (TPS): señal alta
P0125|El motor tarda demasiado en calentarse para regular la mezcla
P0128|El motor no alcanza la temperatura de trabajo (termostato)
P0130|Sonda lambda 1: circuito
P0131|Sonda lambda 1: tensión baja
P0132|Sonda lambda 1: tensión alta
P0133|Sonda lambda 1: respuesta lenta
P0134|Sonda lambda 1: sin actividad
P0135|Calefactor de la sonda lambda 1: avería
P0136|Sonda lambda 2: circuito
P0137|Sonda lambda 2: tensión baja
P0138|Sonda lambda 2: tensión alta
P0140|Sonda lambda 2: sin actividad
P0141|Calefactor de la sonda lambda 2: avería
P0171|Mezcla demasiado pobre
P0172|Mezcla demasiado rica
P0201|Inyector del cilindro 1: circuito
P0202|Inyector del cilindro 2: circuito
P0217|Motor sobrecalentado
P0219|Motor pasado de vueltas
P0230|Bomba de gasolina: circuito
P0261|Inyector del cilindro 1: señal baja
P0262|Inyector del cilindro 1: señal alta
P0264|Inyector del cilindro 2: señal baja
P0265|Inyector del cilindro 2: señal alta
P0300|Fallos de encendido en varios cilindros
P0301|Fallos de encendido en el cilindro 1
P0302|Fallos de encendido en el cilindro 2
P0325|Sensor de picado: circuito
P0335|Sensor de posición del cigüeñal: circuito
P0336|Sensor de posición del cigüeñal: valor fuera de rango
P0337|Sensor de posición del cigüeñal: señal baja
P0338|Sensor de posición del cigüeñal: señal alta
P0340|Sensor de posición del árbol de levas: circuito
P0351|Bobina de encendido 1: circuito
P0352|Bobina de encendido 2: circuito
P0420|Catalizador: rendimiento bajo
P0443|Válvula de purga de vapores de gasolina: circuito
P0444|Válvula de purga de vapores de gasolina: circuito abierto
P0445|Válvula de purga de vapores de gasolina: cortocircuito
P0458|Válvula de purga de vapores de gasolina: señal baja
P0459|Válvula de purga de vapores de gasolina: señal alta
P0460|Sensor de nivel de gasolina: circuito
P0480|Ventilador del radiador: circuito
P0500|Sensor de velocidad: avería
P0501|Sensor de velocidad: valor fuera de rango
P0505|Control del ralentí: avería
P0506|Ralentí más bajo de lo previsto
P0507|Ralentí más alto de lo previsto
P0560|Tensión de la batería: avería
P0562|Tensión de la batería baja
P0563|Tensión de la batería alta
P0601|Centralita: error de memoria
P0602|Centralita: sin programar
P0603|Centralita: error de memoria de datos guardados
P0604|Centralita: error de memoria RAM
P0605|Centralita: error de memoria ROM
P0606|Centralita: fallo del procesador
P0627|Bomba de gasolina: circuito abierto
P0628|Bomba de gasolina: señal baja
P0629|Bomba de gasolina: señal alta
P0641|Alimentación de 5 V de los sensores: circuito
P0650|Testigo de avería del cuadro: circuito
P0685|Relé principal: circuito
P0705|Sensor de marcha engranada: circuito
P0914|Sensor de marcha engranada: circuito
P2300|Bobina de encendido 1: señal baja
P2301|Bobina de encendido 1: señal alta
P2303|Bobina de encendido 2: señal baja
P2304|Bobina de encendido 2: señal alta
U0001|Red CAN de la moto: avería
U0073|Red CAN de la moto: desconectada
U0100|Sin comunicación con la centralita del motor
U0121|Sin comunicación con el ABS
U0155|Sin comunicación con el cuadro de instrumentos
""".trim().lines().associate { it.substringBefore('|') to it.substringAfter('|') }

    fun describe(code: String): String = texts[code] ?: when {
        code.length < 3 -> "Código sin descripción"
        // Segundo carácter 1 (y P30xx a P33xx): lo define cada fabricante
        code[1] == '1' || code.startsWith("P30") || code.startsWith("P31") || code.startsWith("P32") || code.startsWith("P33") ->
            "Código propio de la marca: búscalo en el manual de taller"
        code[0] == 'P' -> when (code[2]) {
            '0', '1', '2' -> "Admisión, gasolina o mezcla"
            '3' -> "Encendido"
            '4' -> "Control de emisiones"
            '5' -> "Velocidad, ralentí o alimentación eléctrica"
            '6' -> "Centralita y sus salidas"
            else -> "Transmisión"
        }
        code[0] == 'C' -> "Chasis (frenos, ABS, suspensión)"
        code[0] == 'B' -> "Carrocería y cuadro"
        else -> "Comunicación entre centralitas"
    }
}
