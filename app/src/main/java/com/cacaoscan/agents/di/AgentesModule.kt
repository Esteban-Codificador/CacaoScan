package com.cacaoscan.agents.di

import android.content.Context
import androidx.room.Room
import com.cacaoscan.agents.android.ClasificadorModelo
import com.cacaoscan.agents.android.Clasificador
import com.cacaoscan.agents.android.FakeClasificador
import com.cacaoscan.agents.core.BitacoraAgentes
import com.cacaoscan.agents.core.OrquestadorAgentes
import com.cacaoscan.agents.data.AgentLogDao
import com.cacaoscan.agents.data.AgentesDatabase
import com.cacaoscan.agents.data.BitacoraRoom
import com.cacaoscan.domain.usecase.ClassifyPodImageUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AgentesModule {

    /**
     * true: los agentes usan [FakeClasificador] (probabilidades fijas) para
     * probar el flujo sin el modelo. false: usan el modelo real de la app.
     */
    private const val USAR_CLASIFICADOR_FALSO = false

    @Provides
    @Singleton
    fun provideAgentesDatabase(@ApplicationContext context: Context): AgentesDatabase =
        Room.databaseBuilder(context, AgentesDatabase::class.java, AgentesDatabase.NAME).build()

    @Provides
    fun provideAgentLogDao(database: AgentesDatabase): AgentLogDao = database.agentLogDao()

    @Provides
    @Singleton
    fun provideBitacoraAgentes(dao: AgentLogDao): BitacoraAgentes = BitacoraRoom(dao)

    @Provides
    @Singleton
    fun provideClasificador(clasificarImagen: ClassifyPodImageUseCase): Clasificador =
        if (USAR_CLASIFICADOR_FALSO) FakeClasificador() else ClasificadorModelo(clasificarImagen)

    @Provides
    @Singleton
    fun provideOrquestadorAgentes(bitacora: BitacoraAgentes, clock: Clock): OrquestadorAgentes =
        OrquestadorAgentes(bitacora, reloj = clock::millis)
}
