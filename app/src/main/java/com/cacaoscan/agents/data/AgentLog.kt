package com.cacaoscan.agents.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import com.cacaoscan.agents.core.BitacoraAgentes
import com.cacaoscan.agents.core.CodigosDecision
import com.cacaoscan.agents.core.RegistroAgente
import com.cacaoscan.agents.core.decision.AgenteDecision
import com.cacaoscan.domain.model.PodCondition

/**
 * Fila de la tabla agent_log: una decision de un agente.
 *
 * Para la sustentacion se puede consultar en Android Studio con
 * App Inspection -> Database Inspector -> agentes.db -> agent_log.
 */
@Entity(
    tableName = "agent_log",
    indices = [Index(value = ["agente", "fecha"])],
)
data class AgentLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,

    /** Milisegundos desde epoch (UTC). */
    @ColumnInfo(name = "fecha")
    val fecha: Long,

    @ColumnInfo(name = "agente")
    val agente: String,

    @ColumnInfo(name = "entrada_resumida")
    val entradaResumida: String,

    @ColumnInfo(name = "decision")
    val decision: String,

    @ColumnInfo(name = "motivo")
    val motivo: String,
)

@Dao
interface AgentLogDao {

    @Insert
    suspend fun insertar(filas: List<AgentLogEntity>)

    /** Decisiones de un agente filtradas por codigo, de la mas reciente a la mas antigua. */
    @Query(
        "SELECT decision FROM agent_log " +
            "WHERE agente = :agente AND decision IN (:codigos) " +
            "ORDER BY fecha DESC, id DESC LIMIT :limite",
    )
    suspend fun ultimasDecisiones(agente: String, codigos: List<String>, limite: Int): List<String>
}

/**
 * Base de datos propia de los agentes, separada de cacaoscan.db.
 *
 * Asi el paquete de agentes se puede quitar sin migrar ni tocar la base del
 * historial de revisiones.
 */
@Database(
    entities = [AgentLogEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class AgentesDatabase : RoomDatabase() {

    abstract fun agentLogDao(): AgentLogDao

    companion object {
        const val NAME = "agentes.db"
    }
}

/** Implementacion Room de la bitacora de los agentes. */
class BitacoraRoom(private val dao: AgentLogDao) : BitacoraAgentes {

    override suspend fun registrar(registros: List<RegistroAgente>) {
        dao.insertar(
            registros.map {
                AgentLogEntity(
                    fecha = it.fechaEpochMs,
                    agente = it.agente,
                    entradaResumida = it.entradaResumida,
                    decision = it.decision,
                    motivo = it.motivo,
                )
            },
        )
    }

    override suspend fun ultimasClasificacionesDefinitivas(limite: Int): List<PodCondition> =
        dao.ultimasDecisiones(
            agente = AgenteDecision.NOMBRE,
            codigos = CodigosDecision.DEFINITIVOS,
            limite = limite,
        ).mapNotNull(CodigosDecision::condicionDe)
}
