import { useConfirmDialog } from './useConfirmDialog'

export async function saveWithNamesakeCheck(save, payload) {
  try {
    await save(payload)
  } catch (error) {
    if (error.status !== 409 || error.message !== 'Игрок с таким именем уже существует.') throw error
    const accepted = await useConfirmDialog().confirmAction({
      title: 'Совпадает ФИО игрока',
      message: 'В базе уже есть игрок с таким ФИО. Проверьте дату рождения и команду. Это другой человек?',
      confirmLabel: 'Да, сохранить',
      cancelLabel: 'Вернуться к проверке',
    })
    if (!accepted) return false
    await save({ ...payload, confirmNamesake: true })
  }
  return true
}
