import { Pipe, PipeTransform } from '@angular/core';
import { Sla } from './models';

const madrid = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Europe/Madrid',
  weekday: 'short',
  day: '2-digit',
  month: 'short',
  hour: '2-digit',
  minute: '2-digit',
});

/** Deadlines follow the office clock, whatever the viewer's own time zone is. */
@Pipe({ name: 'madrid' })
export class MadridTimePipe implements PipeTransform {
  transform(value: string | null): string {
    return value ? madrid.format(new Date(value)) : '';
  }
}

@Pipe({ name: 'slaLabel' })
export class SlaLabelPipe implements PipeTransform {
  transform(sla: Sla): string {
    switch (sla.state) {
      case 'MET':
        return 'Met';
      case 'BREACHED':
        return 'Missed';
      case 'PAUSED':
        return 'Paused';
      case 'AT_RISK':
        return `At risk, due ${new MadridTimePipe().transform(sla.due)}`;
      case 'OK':
        return `Due ${new MadridTimePipe().transform(sla.due)}`;
    }
  }
}

export function words(value: string): string {
  return value.charAt(0) + value.slice(1).toLowerCase().replace('_', ' ');
}
