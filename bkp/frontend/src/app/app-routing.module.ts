import { NgModule } from '@angular/core';
import { RouterModule, Routes } from '@angular/router';
import { WipPageComponent } from './pages/wip-page/wip-page.component';

const routes: Routes = [
  {
    path: '',
    component: WipPageComponent,
  },
];
@NgModule({
  imports: [RouterModule.forRoot(routes)],
  exports: [RouterModule],
})
export class AppRoutingModule {}
