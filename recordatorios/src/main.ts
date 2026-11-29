import 'reflect-metadata';
import { Module } from '@nestjs/common';
import { NestFactory } from '@nestjs/core';
import { RepositorioDeRecordatorios } from './datos/repositorio-de-recordatorios';
import { ServicioDeRecordatorios } from './negocio/servicio-de-recordatorios';
import { RecordatoriosController } from './presentacion/recordatorios.controller';
import { SuscriptorTurnoConfirmado } from './presentacion/suscriptor-turno-confirmado';

@Module({
  controllers: [RecordatoriosController],
  providers: [RepositorioDeRecordatorios, ServicioDeRecordatorios, SuscriptorTurnoConfirmado],
})
class RecordatoriosModule {}

async function bootstrap(): Promise<void> {
  const app = await NestFactory.create(RecordatoriosModule);
  app.enableShutdownHooks();
  // HOST por defecto 127.0.0.1: la API no tiene autenticacion. En Docker se
  // define HOST=0.0.0.0 y el puerto se publica solo en la maquina local.
  await app.listen(Number(process.env.PORT ?? 3000), process.env.HOST ?? '127.0.0.1');
}

void bootstrap();
